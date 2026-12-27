package com.agon.app.data

import androidx.room.withTransaction
import com.agon.app.data.db.PlannerDb
import com.agon.app.domain.Workspace
import com.agon.app.sync.FileStore
import com.agon.app.sync.LocalFileStore
import com.agon.app.sync.MarkdownDoc
import com.agon.app.sync.ReadResult
import com.agon.app.sync.SyncCoordinator
import com.agon.app.sync.SyncEngine
import com.agon.app.sync.WorkspaceReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A workspace found in a ZIP or folder. [existing] is set when that workspace is already in the app. */
data class ImportCandidate(val dir: String, val result: ReadResult, val existing: Workspace?)

enum class ImportMode { RESTORE, COPY, REPLACE }

class BackupService(
    private val db: PlannerDb,
    private val engine: SyncEngine,
    private val sync: SyncCoordinator,
    private val local: LocalFileStore,
    val backupsDir: File,
    private val now: () -> Long,
) {
    private val dao = db.dao()

    fun fileName(label: String): String =
        "$label-${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss"))}.zip"

    /** Files are brought up to date first; an export never contains stale Markdown. */
    private suspend fun freshDirs(ids: Collection<String>?): List<String> {
        val report = sync.syncNow()
        if (report.errors.isNotEmpty()) throw IOException("Markdown files are not up to date: ${report.errors.first()}")
        return dao.workspaces().filter { ids == null || it.id in ids }.map { it.dirName }
    }

    /** @param ids workspaces to include, or null for all. */
    suspend fun exportZip(out: OutputStream, ids: Collection<String>? = null): Int = withContext(Dispatchers.IO) {
        val dirs = freshDirs(ids)
        var count = 0
        engine.exclusive {
            ZipOutputStream(out.buffered()).use { zip ->
                dirs.forEach { dir ->
                    local.file(dir).walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.sortedBy { it.path }.forEach { f ->
                        zip.putNextEntry(ZipEntry(f.relativeTo(local.root).invariantSeparatorsPath).apply { time = f.lastModified() })
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        count++
                    }
                }
            }
        }
        if (count == 0) throw IOException("There was nothing to export")
        count
    }

    /** Writes a new, verified ZIP into app storage. Existing backups are never replaced. */
    suspend fun createBackup(label: String, ids: Collection<String>? = null): File = withContext(Dispatchers.IO) {
        backupsDir.mkdirs()
        val base = fileName(label).removeSuffix(".zip")
        val target = generateSequence(1) { it + 1 }.map { File(backupsDir, if (it == 1) "$base.zip" else "$base-$it.zip") }.first { !it.exists() }
        val tmp = File(backupsDir, target.name + ".tmp")
        try {
            val count = exportZip(tmp.outputStream(), ids)
            if (tmp.inputStream().use { readZip(it) }.size < count) throw IOException("The backup could not be verified")
            if (!tmp.renameTo(target)) throw IOException("The backup could not be saved")
        } finally {
            tmp.delete()
        }
        target
    }

    fun backups(): List<File> = backupsDir.listFiles { f -> f.name.endsWith(".zip") }.orEmpty().sortedByDescending { it.lastModified() }

    /** Copies every workspace into a new, uniquely named folder of [store]. */
    suspend fun exportToFolder(store: FileStore, ids: Collection<String>? = null): String = withContext(Dispatchers.IO) {
        val dirs = freshDirs(ids)
        val top = fileName("Year-Planner-export").removeSuffix(".zip")
        engine.exclusive {
            local.list().keys.filter { it.substringBefore('/') in dirs }.forEach { store.write("$top/$it", local.read(it).orEmpty()) }
        }
        top
    }

    suspend fun scanZip(input: InputStream): List<ImportCandidate> = withContext(Dispatchers.IO) {
        candidates(readZip(input).filterKeys { it.endsWith(".md") }.mapValues { it.value.toString(Charsets.UTF_8) })
    }

    suspend fun scanFolder(store: FileStore, folderName: String): List<ImportCandidate> = withContext(Dispatchers.IO) {
        candidates(store.list().keys.associateWith { store.read(it) ?: throw IOException("Could not read $it") }, folderName)
    }

    private suspend fun candidates(files: Map<String, String>, topName: String = "Imported"): List<ImportCandidate> {
        val roots = WorkspaceReader.roots(files.keys)
        if (roots.isEmpty()) throw IOException("No planner workspace was found. Choose a folder or ZIP that contains workspace.md.")
        return roots.map { root ->
            val prefix = if (root.isEmpty()) "" else "$root/"
            val own = files.filterKeys { p -> p.startsWith(prefix) && roots.none { it.length > root.length && p.startsWith("$it/") && it.startsWith(prefix) } }.mapKeys { it.key.removePrefix(prefix) }
            val name = PlannerRepository.dirName(root.substringAfterLast('/').ifEmpty { topName })
            val result = WorkspaceReader.read(own, name, now())
            ImportCandidate(name, result, dao.workspace(result.bundle.workspace.id))
        }
    }

    /** Brings a scanned workspace into the app. Replacing always writes a safety backup first. */
    suspend fun import(c: ImportCandidate, mode: ImportMode): Workspace {
        val current = dao.workspace(c.result.bundle.workspace.id)
        if (mode == ImportMode.REPLACE && current != null) createBackup("before-restore-${current.dirName}", listOf(current.id))
        val ws = engine.exclusive {
            db.withTransaction {
                val replacing = mode == ImportMode.REPLACE && current != null
                if (replacing) dao.deleteWorkspace(current!!.id)
                val clash = !replacing && (current != null || mode == ImportMode.COPY) || engine.hasKnownIds(c.result.bundle)
                val named = if (!replacing && current != null) "${c.result.bundle.workspace.name} (copy)" else c.result.bundle.workspace.name
                val bundle = if (clash) c.result.bundle.withNewIds(named) else c.result.bundle
                val dir = if (replacing) current!!.dirName else engine.uniqueDir(PlannerRepository.dirName(named), local.root.list().orEmpty().toList())
                bundle.copy(workspace = bundle.workspace.copy(dirName = dir)).also { dao.insertBundle(it) }.workspace
            }
        }
        withContext(Dispatchers.IO) {
            c.result.unrecognised.forEach { (path, text) ->
                // Extra notes travel with the workspace; files that could not be parsed are parked outside the active folders.
                val safe = if (WorkspaceReader.kindOf(path) == WorkspaceReader.Kind.Other) path else "Archive/Conflicts/${path.replace('/', '-')}"
                val target = "${ws.dirName}/$safe"
                if (local.read(target) == null) local.write(target, text)
            }
        }
        sync.syncNow()
        return ws
    }

    companion object {
        private const val MAX_BYTES = 200L * 1024 * 1024

        fun readZip(input: InputStream): Map<String, ByteArray> {
            val out = LinkedHashMap<String, ByteArray>()
            var total = 0L
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name.replace('\\', '/').trimStart('/')
                    if (name.split('/').any { it == ".." }) throw IOException("The ZIP contains an unsafe path")
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    while (true) {
                        val n = zip.read(chunk)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw IOException("The ZIP is too large")
                        buffer.write(chunk, 0, n)
                    }
                    if (!name.startsWith("__MACOSX/")) out[name] = buffer.toByteArray()
                }
            }
            if (out.isEmpty()) throw IOException("This is not a readable ZIP file")
            return out
        }
    }
}
