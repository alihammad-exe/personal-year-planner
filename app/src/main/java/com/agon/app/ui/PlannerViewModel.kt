package com.agon.app.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agon.app.PlannerApp
import com.agon.app.data.ImportCandidate
import com.agon.app.data.ImportMode
import com.agon.app.data.Prefs
import com.agon.app.domain.Activities
import com.agon.app.domain.Activity
import com.agon.app.domain.Bundle
import com.agon.app.domain.PlanItem
import com.agon.app.domain.Task
import com.agon.app.domain.Workspace
import com.agon.app.reminders.Reminders
import com.agon.app.sync.SafFileStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate

enum class CalendarMode(val label: String) { YEAR("Year"), MONTH("Month"), WEEK("Week"), DAY("Day") }

data class CalendarState(val mode: CalendarMode, val date: LocalDate)

/** Everything screens need about the open workspace. [bundle] holds live items only. */
data class PlanState(
    val bundle: Bundle,
    val archived: List<PlanItem>,
    val activities: Map<LocalDate, List<Activity>>,
    val today: LocalDate,
) {
    val goals = bundle.goals.associateBy { it.id }
    val milestones = bundle.milestones.associateBy { it.id }
    val ws get() = bundle.workspace
    fun colorOf(item: PlanItem) = when (item) {
        is com.agon.app.domain.Goal -> item.color
        is com.agon.app.domain.Milestone -> Activities.colorOf(item, goals, ws)
        is Task -> Activities.colorOf(item, goals, milestones, ws)
    }
    fun find(id: String): PlanItem? = goals[id] ?: milestones[id] ?: bundle.tasks.find { it.id == id } ?: archived.find { it.id == id }
}

sealed interface AppDialog {
    data class Reschedule(val item: PlanItem) : AppDialog
    data class Delete(val item: PlanItem) : AppDialog
}

class Message(val text: String, val action: String? = null, val onAction: () -> Unit = {})

@OptIn(ExperimentalCoroutinesApi::class)
class PlannerViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as PlannerApp).container
    private val repo = c.repository
    val local get() = c.local
    val prefs: StateFlow<Prefs> = c.settings.prefs
    val syncStatus = c.sync.status

    val today = MutableStateFlow(LocalDate.now())
    val calendar = MutableStateFlow(CalendarState(CalendarMode.MONTH, LocalDate.now()))
    val dialog = MutableStateFlow<AppDialog?>(null)
    val messages = Channel<Message>(Channel.BUFFERED)

    /** Label of a running backup, import or export; null when idle. */
    val busy = MutableStateFlow<String?>(null)
    val candidates = MutableStateFlow<List<ImportCandidate>>(emptyList())
    val backups = MutableStateFlow<List<File>>(emptyList())

    val workspaces: StateFlow<List<Workspace>> = repo.workspaces.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val plan: StateFlow<PlanState?> = combine(repo.workspaces, prefs.map { it.activeWorkspace }.distinctUntilChanged()) { all, id -> all.find { it.id == id } }
        .distinctUntilChanged()
        .flatMapLatest { ws -> if (ws == null) flowOf(null) else combine(repo.observe(ws), today) { b, day -> b to day } }
        .map { pair ->
            pair?.let { (b, day) ->
                val live = b.live()
                PlanState(live, (b.goals + b.milestones + b.tasks).filter { it.archivedAt != null }.sortedByDescending { it.archivedAt }, Activities.index(live, day), day)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            while (true) { refreshToday(); delay(30_000) }
        }
    }

    fun refreshToday() { today.value = LocalDate.now() }

    fun resetCalendar() { refreshToday(); calendar.value = CalendarState(CalendarMode.MONTH, today.value) }
    fun showDate(date: LocalDate, mode: CalendarMode = calendar.value.mode) { calendar.value = CalendarState(mode, date) }

    fun say(text: String, action: String? = null, onAction: () -> Unit = {}) { messages.trySend(Message(text, action, onAction)) }

    /** Data changes run in the app scope so leaving a screen cannot cut them short. */
    private fun change(block: suspend () -> Unit) {
        c.scope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) {
                Log.e("Planner", "Change failed", e)
                say("That change was not saved: ${e.message ?: "unknown error"}")
            }
        }
    }

    // ---------- items ----------

    fun save(item: PlanItem) = change { repo.save(item) }
    fun setDone(item: PlanItem, done: Boolean): Unit = change {
        repo.setDone(item, done)
        if (done) say("Completed \u201C${item.title}\u201D", "Undo") { setDone(item, false) }
    }
    fun reschedule(item: PlanItem, to: LocalDate) = change {
        val before = repo.get(item.type, item.id) ?: return@change
        repo.reschedule(item, to)
        say("Moved to ${to.format(Formats.dayMonth)}", "Undo") { save(before) }
    }
    fun delete(item: PlanItem, withContents: Boolean) = change {
        repo.archive(item, withContents)
        say("Moved to the archive", "Undo") { restore(item) }
    }
    fun restore(item: PlanItem) = change { repo.restore(item) }
    fun deleteForever(item: PlanItem) = change { repo.deleteForever(item); say("Deleted permanently") }
    fun savePeriod(key: String, focus: String, notes: String) = change { plan.value?.let { repo.savePeriod(it.ws.id, key, focus, notes) } }

    // ---------- workspaces ----------

    fun switchTo(ws: Workspace) = repo.switchTo(ws.id)
    fun createWorkspace(name: String, description: String, color: String) = change { repo.createWorkspace(name, description, color); say("Now in \u201C${name.trim()}\u201D") }
    fun saveWorkspace(ws: Workspace) = change { repo.saveWorkspace(ws) }
    fun archiveWorkspace(ws: Workspace, archived: Boolean) = change { repo.setWorkspaceArchived(ws.id, archived) }
    fun deleteWorkspace(ws: Workspace) = task("Backing up and deleting") {
        val file = c.backup.createBackup("before-delete-${ws.dirName}", listOf(ws.id))
        repo.deleteWorkspace(ws.id)
        "Deleted. A backup is in Data and backups: ${file.name}"
    }

    // ---------- settings ----------

    fun updatePrefs(change: (Prefs) -> Prefs) {
        val before = prefs.value
        c.settings.update(change)
        val after = prefs.value
        if (before.sundayStart != after.sundayStart) c.sync.request()
        if (before.reminders != after.reminders || before.reminderMinute != after.reminderMinute) Reminders.scheduleDaily(getApplication(), after)
    }

    // ---------- backup, import, export ----------

    private fun task(label: String, block: suspend () -> String?) {
        if (busy.value != null) return
        busy.value = label
        c.scope.launch {
            try { block()?.let { say(it) } } catch (e: CancellationException) { throw e } catch (e: Exception) {
                Log.e("Planner", label, e)
                say("$label failed: ${e.message ?: "unknown error"}")
            } finally {
                busy.value = null
                backups.value = c.backup.backups()
            }
        }
    }

    private val resolver get() = getApplication<Application>().contentResolver
    fun fileName(label: String) = c.backup.fileName(label)
    fun refreshBackups() { viewModelScope.launch(Dispatchers.IO) { backups.value = c.backup.backups() } }
    fun syncNow() = task("Synchronising") {
        c.sync.syncNow()
        if (syncStatus.value.errors.isEmpty()) "Markdown files are up to date" else "Some files could not be written"
    }
    fun createBackup() = task("Backup") { "Saved ${c.backup.createBackup("Year-Planner").name}" }
    fun deleteBackup(f: File) = task("Deleting backup") { withContext(Dispatchers.IO) { f.delete() }; "Backup deleted" }
    fun exportZip(uri: Uri, ids: List<String>?) = task("Export") {
        val out = withContext(Dispatchers.IO) { resolver.openOutputStream(uri, "wt") } ?: throw IOException("The file could not be opened")
        "Exported ${c.backup.exportZip(out, ids)} files"
    }
    fun exportFolder(tree: Uri, ids: List<String>?) = task("Export") { "Exported to ${c.backup.exportToFolder(SafFileStore(resolver, tree), ids)}" }
    fun scanZip(uri: Uri) = task("Reading backup") {
        candidates.value = c.backup.scanZip(withContext(Dispatchers.IO) { resolver.openInputStream(uri) } ?: throw IOException("The file could not be opened"))
        null
    }
    fun scanBackup(f: File) = task("Reading backup") { candidates.value = c.backup.scanZip(withContext(Dispatchers.IO) { f.inputStream() }); null }
    fun scanFolder(tree: Uri) = task("Reading folder") {
        candidates.value = c.backup.scanFolder(SafFileStore(resolver, tree), tree.lastPathSegment.orEmpty().substringAfterLast(':').substringAfterLast('/').ifBlank { "Imported" })
        null
    }
    fun import(choices: List<Pair<ImportCandidate, ImportMode>>) = task("Import") {
        candidates.value = emptyList()
        var last: Workspace? = null
        choices.forEach { (cand, mode) -> last = c.backup.import(cand, mode) }
        last?.takeIf { it.archivedAt == null }?.let { repo.switchTo(it.id) }
        repo.prepare()
        "Imported ${choices.size} workspace${if (choices.size == 1) "" else "s"}"
    }
    fun saveCopy(source: File, uri: Uri) = task("Saving") {
        withContext(Dispatchers.IO) { (resolver.openOutputStream(uri, "wt") ?: throw IOException("The file could not be opened")).use { o -> source.inputStream().use { it.copyTo(o) } } }
        "Saved"
    }
    fun linkFolder(uri: Uri) = task("Linking folder") {
        val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(uri, flags)
        c.db.dao().deleteRecords(SafFileStore(resolver, uri).id)
        c.settings.update { it.copy(linkedFolder = uri.toString()) }
        c.sync.syncNow()
        if (syncStatus.value.errors.isEmpty()) "Folder linked and up to date" else "Folder linked, but some files could not be written"
    }
    fun unlinkFolder() {
        val uri = prefs.value.linkedFolder
        c.settings.update { it.copy(linkedFolder = "") }
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        say("Folder unlinked. The files in it were left as they are.")
    }
}
