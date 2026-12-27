package com.agon.app.sync

import androidx.room.withTransaction
import com.agon.app.data.db.PlannerDb
import com.agon.app.domain.Goal
import com.agon.app.domain.ItemType
import com.agon.app.domain.Milestone
import com.agon.app.domain.Period
import com.agon.app.domain.Periods
import com.agon.app.domain.PlanItem
import com.agon.app.domain.Progress
import com.agon.app.domain.Status
import com.agon.app.domain.SyncRecord
import com.agon.app.domain.Task
import com.agon.app.domain.Workspace
import com.agon.app.domain.newId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

data class SyncReport(
    var written: Int = 0,
    var pulled: Int = 0,
    val conflicts: MutableList<String> = mutableListOf(),
    val warnings: MutableList<String> = mutableListOf(),
    val errors: MutableList<String> = mutableListOf(),
)

/** Keeps derived state right: parent completion and frozen history. Call inside a transaction. */
class Maintenance(private val db: PlannerDb, val firstDay: () -> DayOfWeek, val today: () -> LocalDate, val now: () -> Long) {
    suspend fun closePeriods(ws: String) {
        val b = db.dao().bundle(ws) ?: return
        Progress.closePeriods(b, today(), firstDay(), now()).takeIf { it.isNotEmpty() }?.let { db.dao().putPeriods(it) }
    }

    suspend fun normalize(ws: String) {
        val b = db.dao().bundle(ws) ?: return
        val (goals, milestones) = Progress.normalize(b, now())
        if (goals.isNotEmpty()) db.dao().putGoals(goals)
        if (milestones.isNotEmpty()) db.dao().putMilestones(milestones)
    }
}

/**
 * Two-way synchronisation between the database and a [FileStore].
 *
 * [SyncRecord] remembers the exact text last seen in the store. A file that differs from its record
 * was edited elsewhere and is merged into the database; a rendering that differs from its record was
 * changed in the app and is written out. Nothing is overwritten or deleted unless its content matches
 * the record, otherwise a copy goes to `Archive/Conflicts`.
 */
class SyncEngine(private val db: PlannerDb, private val maintenance: Maintenance) {
    private val dao = db.dao()
    private val mutex = Mutex()
    private val now get() = maintenance.now()

    suspend fun sync(store: FileStore): SyncReport = withContext(Dispatchers.IO) {
        mutex.withLock {
            val report = SyncReport()
            try {
                followRenames(store)
                pull(store, report)
                push(store, report)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report.errors += e.message ?: e.javaClass.simpleName
            }
            report
        }
    }

    /** Runs [block] while no synchronisation is active. */
    suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }

    // ---------- renames made in the app ----------

    private suspend fun followRenames(store: FileStore) {
        val records = dao.records(store.id)
        for (ws in dao.workspaces()) {
            val own = records.filter { it.workspaceId == ws.id }
            val old = own.map { it.path.substringBefore('/') }.distinct().singleOrNull() ?: continue
            if (old != ws.dirName && store.renameDir(old, ws.dirName)) moveRecords(own, old, ws.dirName)
        }
    }

    private suspend fun moveRecords(own: List<SyncRecord>, from: String, to: String) = db.withTransaction {
        own.forEach {
            dao.deleteRecord(it.store, it.path)
            dao.put(it.copy(path = to + it.path.removePrefix(from)))
        }
    }

    // ---------- store -> database ----------

    private suspend fun pull(store: FileStore, report: SyncReport) {
        val listing = store.list()
        for ((dir, paths) in listing.keys.filter { '/' in it }.groupBy { it.substringBefore('/') }) {
            try {
                pullDirectory(store, dir, paths, listing, report)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report.errors += "$dir: ${e.message}"
            }
        }
    }

    private suspend fun pullDirectory(store: FileStore, dir: String, paths: List<String>, listing: Map<String, String>, report: SyncReport) {
        var records = dao.records(store.id).associateBy { it.path }
        var ws = dao.workspaces().find { it.dirName == dir }
        val head = "$dir/workspace.md"
        if (ws != null && head in listing && records.values.none { it.workspaceId == ws!!.id }) {
            val id = store.read(head)?.let { runCatching { MarkdownDoc.parse(it)["id"] }.getOrNull() }.orEmpty()
            if (id.isNotBlank() && id != ws.id) {
                // Same folder name, different workspace. Ours steps aside; the folder is imported below.
                dao.put(ws.copy(dirName = uniqueDir(ws.dirName, listing.keys.map { it.substringBefore('/') })))
                ws = null
            }
        }
        if (ws == null) {
            ws = adopt(store, dir, paths, listing, records, report) ?: return
            records = dao.records(store.id).associateBy { it.path }
        }
        var touched = false
        for (path in paths.sortedBy { priority(it.removePrefix("$dir/")) }) {
            val kind = WorkspaceReader.kindOf(path.removePrefix("$dir/"))
            val rec = records[path]
            if (kind == WorkspaceReader.Kind.Other || rec != null && rec.hash.isNotEmpty() && rec.stamp == listing[path]) continue
            try {
                val text = store.read(path) ?: continue
                val h = hash(text)
                if (rec != null && rec.hash == h) { dao.put(rec.copy(stamp = listing.getValue(path))); continue }
                val unfinished = rec != null && (text.isBlank() || rec.hash.startsWith(PENDING) && (rec.content.startsWith(text) || h == previousHash(rec)))
                if (unfinished) { dao.put(rec!!.copy(hash = "", stamp = "")); continue }
                val accepted = db.withTransaction { apply(store, ws, path, kind, text, rec, records, listing, report) }
                if (accepted) {
                    dao.put(SyncRecord(store.id, path, ws.id, h, listing.getValue(path), text))
                    report.pulled++; touched = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: MalformedMarkdown) {
                report.warnings += "$path: ${e.message}"
                if (rec != null) { keepCopy(store, ws.dirName, path, store.read(path).orEmpty(), report); dao.put(rec.copy(hash = "", stamp = "")) }
            } catch (e: Exception) {
                report.errors += "$path: ${e.message}"
            }
        }
        if (touched) db.withTransaction { maintenance.normalize(ws.id) }
    }

    private fun priority(path: String) = when (WorkspaceReader.kindOf(path)) {
        WorkspaceReader.Kind.Workspace -> 0
        is WorkspaceReader.Kind.Item -> 1
        else -> 2
    }

    /** Handles a folder that no current workspace claims: a rename, a copy or a workspace to import. */
    private suspend fun adopt(
        store: FileStore, dir: String, paths: List<String>, listing: Map<String, String>, records: Map<String, SyncRecord>, report: SyncReport,
    ): Workspace? {
        if (records.keys.any { it.startsWith("$dir/") }) return null // deleted in the app; push cleans it up
        val head = "$dir/workspace.md"
        if (head !in listing) return null
        val texts = paths.associateWith { store.read(it) ?: throw java.io.IOException("Could not read $it") }
        val result = WorkspaceReader.read(texts.mapKeys { it.key.removePrefix("$dir/") }, dir, now)
        val existing = dao.workspace(result.bundle.workspace.id)
        if (existing != null) {
            val own = records.values.filter { it.workspaceId == existing.id }
            if (own.isNotEmpty() && listing.keys.none { it.startsWith("${existing.dirName}/") }) {
                dao.put(existing.copy(dirName = dir))
                moveRecords(own, existing.dirName, dir)
                return existing.copy(dirName = dir)
            }
        }
        val fresh = existing == null && !hasKnownIds(result.bundle)
        val bundle = if (fresh) result.bundle else result.bundle.withNewIds(if (existing != null) "${result.bundle.workspace.name} (copy)" else result.bundle.workspace.name)
        db.withTransaction {
            dao.insertBundle(bundle)
            texts.forEach { (path, text) ->
                val rel = path.removePrefix("$dir/")
                if (rel !in result.unrecognised) dao.put(SyncRecord(store.id, path, bundle.workspace.id, hash(text), listing.getValue(path), text))
            }
            maintenance.normalize(bundle.workspace.id)
        }
        report.pulled += texts.size
        report.warnings += result.warnings.map { "$dir/$it" }
        return dao.workspace(bundle.workspace.id)
    }

    suspend fun hasKnownIds(b: com.agon.app.domain.Bundle) =
        b.goals.any { dao.goal(it.id) != null } || b.milestones.any { dao.milestone(it.id) != null } || b.tasks.any { dao.task(it.id) != null }

    suspend fun uniqueDir(wanted: String, taken: Collection<String>): String {
        val used = (taken + dao.workspaces().map { it.dirName }).map { it.lowercase() }.toSet()
        return generateSequence(1) { it + 1 }.map { if (it == 1) wanted else "$wanted-$it" }.first { it.lowercase() !in used }
    }

    /** Merges one externally changed file. Returns false when the file must not be tracked. */
    private suspend fun apply(
        store: FileStore, ws: Workspace, path: String, kind: WorkspaceReader.Kind, text: String, rec: SyncRecord?,
        records: Map<String, SyncRecord>, listing: Map<String, String>, report: SyncReport,
    ): Boolean {
        val raw = MarkdownDoc.parse(text)
        when (kind) {
            WorkspaceReader.Kind.Readme -> {
                if (rec != null) keepCopy(store, ws.dirName, path, text, report)
            }
            WorkspaceReader.Kind.Workspace -> {
                val current = dao.workspace(ws.id) ?: return false
                merge(store, current.dirName, path, text, raw, rec?.content, MarkdownCodec.toDoc(current), report)?.let {
                    dao.put(MarkdownCodec.toWorkspace(it, current.dirName, now).copy(id = current.id))
                }
            }
            is WorkspaceReader.Kind.PeriodFile -> {
                val current = dao.period(ws.id, kind.key) ?: Period(ws.id, kind.key, updatedAt = ws.createdAt)
                val range = Periods.range(kind.key, maintenance.firstDay())
                merge(store, ws.dirName, path, text, raw, rec?.content, MarkdownCodec.toDoc(current, range.start, range.endInclusive), report)?.let {
                    dao.put(MarkdownCodec.toPeriod(it, ws.id, kind.key, now))
                }
                applyChecks(ws, raw, rec)
            }
            is WorkspaceReader.Kind.Item -> {
                val existing = raw["id"].takeIf { it.isNotBlank() }?.let { load(kind.type, it) }
                if (existing == null && rec != null) { keepCopy(store, ws.dirName, path, text, report); return true }
                val rel = path.removePrefix("${ws.dirName}/")
                val copied = existing != null && (existing.workspaceId != ws.id || existing.path != rel && "${ws.dirName}/${existing.path}" in listing)
                if (existing == null || copied) {
                    val (doc, bad) = MarkdownCodec.sanitize(raw.resolveDuplicates(null), null)
                    if (bad.isNotEmpty()) { keepCopy(store, ws.dirName, path, text, report); report.warnings += "$path: could not read ${bad.joinToString()}" }
                    val item = fromDoc(kind.type, if (copied) doc.with("id" to newId()) else doc, ws.id, kind.file)
                    put(item.archived(if (kind.archived) item.archivedAt ?: now else item.archivedAt))
                } else {
                    val baseRec = rec ?: records["${ws.dirName}/${existing.path}"]
                    val merged = merge(store, ws.dirName, path, text, raw, baseRec?.content, docOf(existing), report)
                    val item = if (merged != null) fromDoc(kind.type, merged, ws.id, kind.file) else existing.withFile(kind.file)
                    val moved = existing.path != rel
                    put(item.archived(when {
                        kind.archived -> item.archivedAt ?: now
                        moved && existing.archivedAt != null -> null
                        else -> item.archivedAt
                    }))
                }
                applyChecks(ws, raw, rec)
            }
            WorkspaceReader.Kind.Other -> return false
        }
        return true
    }

    /** Returns the merged document, or null when the database already has everything. */
    private fun merge(
        store: FileStore, dir: String, path: String, text: String, raw: MarkdownDoc, baseText: String?, ours: MarkdownDoc, report: SyncReport,
    ): MarkdownDoc? {
        val base = baseText?.let { runCatching { MarkdownDoc.parse(it) }.getOrNull() }
        val (safe, bad) = MarkdownCodec.sanitize(raw.resolveDuplicates(base), base ?: ours)
        val added = if (base == null) emptyList() else WorkspaceWriter.addedLines(base.generated, raw.generated)
        val result = Merger.merge(base, ours, safe)
        if (result.conflict || bad.isNotEmpty()) {
            keepCopy(store, dir, path, if (result.keptOurs) text else MarkdownDoc.render(ours, ours["title"], ""), report)
            if (bad.isNotEmpty()) report.warnings += "$path: could not read ${bad.joinToString()}"
        }
        val doc = if (added.isEmpty()) result.doc else
            result.doc.with(MarkdownDoc.NOTES to listOf(result.doc[MarkdownDoc.NOTES], added.joinToString("\n")).filter { it.isNotBlank() }.joinToString("\n\n"))
        return if (doc.fields == ours.fields) null else doc.with("updated" to Instant.ofEpochSecond(now).toString())
    }

    /** Applies checkboxes ticked inside generated lists, such as a weekly file. */
    private suspend fun applyChecks(ws: Workspace, theirs: MarkdownDoc, rec: SyncRecord?) {
        val before = WorkspaceWriter.checks(MarkdownDoc.parse(rec?.content ?: return).generated)
        val changed = WorkspaceWriter.checks(theirs.generated).filter { (k, v) -> before[k] != null && before[k] != v }
        if (changed.isEmpty()) return
        val b = dao.bundle(ws.id)?.live() ?: return
        fun status(done: Boolean) = if (done) Status.COMPLETED else Status.IN_PROGRESS
        changed.forEach { (key, done) ->
            val at = if (done) now else null
            when (key.first) {
                ItemType.TASK -> b.tasks.find { it.file == key.second }?.let { dao.put(it.copy(done = done, completedAt = at, updatedAt = now)) }
                ItemType.MILESTONE -> b.milestones.find { it.file == key.second && !Progress.hasChildren(it, b) }
                    ?.let { dao.put(it.copy(status = status(done), completedAt = at, updatedAt = now)) }
                ItemType.GOAL -> b.goals.find { it.file == key.second && !Progress.hasChildren(it, b) }
                    ?.let { dao.put(it.copy(status = status(done), completedAt = at, updatedAt = now)) }
            }
        }
    }

    private suspend fun load(type: ItemType, id: String): PlanItem? = when (type) {
        ItemType.GOAL -> dao.goal(id); ItemType.MILESTONE -> dao.milestone(id); ItemType.TASK -> dao.task(id)
    }

    private suspend fun put(item: PlanItem) = when (item) {
        is Goal -> dao.put(item); is Milestone -> dao.put(item); is Task -> dao.put(item)
    }

    private fun docOf(item: PlanItem) = when (item) {
        is Goal -> MarkdownCodec.toDoc(item); is Milestone -> MarkdownCodec.toDoc(item); is Task -> MarkdownCodec.toDoc(item)
    }

    private fun fromDoc(type: ItemType, d: MarkdownDoc, ws: String, file: String): PlanItem = when (type) {
        ItemType.GOAL -> MarkdownCodec.toGoal(d, ws, file, now)
        ItemType.MILESTONE -> MarkdownCodec.toMilestone(d, ws, file, now)
        ItemType.TASK -> MarkdownCodec.toTask(d, ws, file, now)
    }

    private fun PlanItem.archived(at: Long?): PlanItem = when (this) {
        is Goal -> copy(archivedAt = at); is Milestone -> copy(archivedAt = at); is Task -> copy(archivedAt = at)
    }

    private fun PlanItem.withFile(name: String): PlanItem = when (this) {
        is Goal -> copy(file = name); is Milestone -> copy(file = name); is Task -> copy(file = name)
    }

    private fun keepCopy(store: FileStore, dir: String, path: String, text: String, report: SyncReport) {
        val time = Instant.ofEpochSecond(now).toString().replace(":", "").removeSuffix("Z")
        val name = path.substringAfterLast('/').removeSuffix(".md")
        val target = generateSequence(1) { it + 1 }.map { "$dir/Archive/Conflicts/$name-$time${if (it == 1) "" else "-$it"}.md" }.first { store.read(it) == null }
        store.write(target, text)
        report.conflicts += target
    }

    // ---------- database -> store ----------

    private suspend fun push(store: FileStore, report: SyncReport) {
        val writer = WorkspaceWriter(maintenance.firstDay())
        val desired = LinkedHashMap<String, Pair<Workspace, String>>()
        for (ws in dao.workspaces()) {
            val bundle = dao.bundle(ws.id) ?: continue
            writer.render(bundle).forEach { (path, text) -> desired["${bundle.workspace.dirName}/$path"] = bundle.workspace to text }
        }
        val records = dao.records(store.id).associateBy { it.path }
        val listing = store.list()
        for ((path, value) in desired) {
            val (ws, text) = value
            val rec = records[path]
            val h = hash(text)
            if (rec?.hash == h && path in listing) continue
            try {
                val current = if (path in listing && rec?.stamp != listing[path]) store.read(path) else null
                if (current != text) {
                    val known = rec != null && (rec.hash.isEmpty() || rec.hash.startsWith(PENDING) || current != null && hash(current) == rec.hash)
                    if (!current.isNullOrBlank() && !known) keepCopy(store, ws.dirName, path, current, report)
                    dao.put(SyncRecord(store.id, path, ws.id, "$PENDING$h:${previousHash(rec)}", "", text))
                    val stamp = store.write(path, text)
                    dao.put(SyncRecord(store.id, path, ws.id, h, stamp, text))
                    report.written++
                } else dao.put(SyncRecord(store.id, path, ws.id, h, listing.getValue(path), text))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report.errors += "$path: ${e.message}"
            }
        }
        for ((path, rec) in records) {
            if (path in desired) continue
            try {
                if (path in listing) {
                    val text = store.read(path)
                    if (text != null && rec.hash.isNotEmpty() && !rec.hash.startsWith(PENDING) && hash(text) != rec.hash) {
                        val dir = dao.workspace(rec.workspaceId)?.dirName ?: path.substringBefore('/')
                        keepCopy(store, dir, path, text, report)
                    }
                    store.delete(path)
                }
                dao.deleteRecord(store.id, path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report.errors += "$path: ${e.message}"
            }
        }
        store.pruneEmptyDirs()
    }

    companion object {
        /**
         * A record is marked `pending:<new hash>:<old hash>` just before its file is written. If the write
         * fails, a file with the old text or part of the new text is recognised as ours, not as an outside edit.
         */
        private const val PENDING = "pending:"
        private fun previousHash(rec: SyncRecord?) = rec?.hash.orEmpty().let { if (it.startsWith(PENDING)) it.substringAfterLast(':') else it }
        fun hash(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
