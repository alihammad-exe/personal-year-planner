package com.agon.app.data

import androidx.room.withTransaction
import com.agon.app.data.db.PlannerDb
import com.agon.app.domain.Bundle
import com.agon.app.domain.Goal
import com.agon.app.domain.ItemType
import com.agon.app.domain.Milestone
import com.agon.app.domain.Period
import com.agon.app.domain.PlanItem
import com.agon.app.domain.Progress
import com.agon.app.domain.Status
import com.agon.app.domain.Task
import com.agon.app.domain.Workspace
import com.agon.app.sync.Maintenance
import com.agon.app.sync.SyncEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** The only way the app changes planner data. Every change ends with a Markdown sync request. */
class PlannerRepository(
    private val db: PlannerDb,
    private val maintenance: Maintenance,
    private val engine: SyncEngine,
    private val settings: Settings,
    private val requestSync: () -> Unit,
) {
    private val dao = db.dao()
    private val now get() = maintenance.now()
    val workspaces: Flow<List<Workspace>> = dao.observeWorkspaces()

    fun observe(ws: Workspace): Flow<Bundle> =
        combine(dao.observeGoals(ws.id), dao.observeMilestones(ws.id), dao.observeTasks(ws.id), dao.observePeriods(ws.id)) { g, m, t, p -> Bundle(ws, g, m, t, p) }

    private suspend fun <T> mutate(ws: String, block: suspend () -> T): T {
        val result = db.withTransaction {
            maintenance.closePeriods(ws)
            block().also { maintenance.normalize(ws) }
        }
        requestSync()
        return result
    }

    // ---------- workspaces ----------

    /** Makes sure there is an open workspace, and freezes history for periods that ended while the app was closed. */
    suspend fun prepare() {
        val open = dao.workspaces().filter { it.archivedAt == null }
        if (open.isEmpty()) {
            val today = maintenance.today()
            createWorkspace("${if (today.monthValue >= 11) today.year + 1 else today.year} Planner")
        } else {
            if (open.none { it.id == settings.prefs.value.activeWorkspace }) switchTo(open.first().id)
            open.forEach { ws -> db.withTransaction { maintenance.closePeriods(ws.id); maintenance.normalize(ws.id) } }
        }
        requestSync()
    }

    fun switchTo(id: String) = settings.update { it.copy(activeWorkspace = id) }

    suspend fun createWorkspace(name: String, description: String = "", color: String = "#5B6FB5"): Workspace {
        val clean = name.trim().ifBlank { "Workspace" }
        val ws = Workspace(
            name = clean, dirName = engine.uniqueDir(dirName(clean), emptyList()), description = description, color = color,
            createdAt = now, updatedAt = now,
        )
        dao.put(ws)
        switchTo(ws.id)
        requestSync()
        return ws
    }

    suspend fun saveWorkspace(ws: Workspace) {
        val old = dao.workspace(ws.id) ?: return
        val dir = if (old.name == ws.name) old.dirName else {
            val others = dao.workspaces().filter { it.id != ws.id }.map { it.dirName.lowercase() }.toSet()
            val wanted = dirName(ws.name)
            generateSequence(1) { it + 1 }.map { if (it == 1) wanted else "$wanted-$it" }.first { it.lowercase() !in others }
        }
        dao.put(ws.copy(dirName = dir, updatedAt = now))
        requestSync()
    }

    suspend fun setWorkspaceArchived(id: String, archived: Boolean) {
        val ws = dao.workspace(id) ?: return
        dao.put(ws.copy(archivedAt = if (archived) now else null, updatedAt = now))
        prepare()
    }

    /** The caller must have written a safety backup first. */
    suspend fun deleteWorkspace(id: String) {
        dao.deleteWorkspace(id)
        prepare()
    }

    // ---------- items ----------

    suspend fun get(type: ItemType, id: String): PlanItem? = when (type) {
        ItemType.GOAL -> dao.goal(id); ItemType.MILESTONE -> dao.milestone(id); ItemType.TASK -> dao.task(id)
    }

    private suspend fun nextFile(ws: String, type: ItemType): String {
        val used = when (type) {
            ItemType.GOAL -> dao.goals(ws); ItemType.MILESTONE -> dao.milestones(ws); ItemType.TASK -> dao.tasks(ws)
        }.map { it.file }
        val max = used.mapNotNull { Regex("${type.prefix}-(\\d+)").matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0
        return "%s-%03d".format(java.util.Locale.ROOT, type.prefix, max + 1)
    }

    /** Creates or updates. */
    suspend fun save(item: PlanItem): PlanItem = mutate(item.workspaceId) {
        val file = item.file.ifBlank { nextFile(item.workspaceId, item.type) }
        val saved: PlanItem = when (item) {
            is Goal -> item.copy(file = file, title = item.title.trim(), updatedAt = now, completedAt = if (item.isDone) item.completedAt ?: now else null)
            is Milestone -> item.copy(file = file, title = item.title.trim(), updatedAt = now, completedAt = if (item.isDone) item.completedAt ?: now else null)
            is Task -> {
                // A task in a milestone belongs to that milestone's goal.
                val goal = item.milestoneId?.let { dao.milestone(it)?.goalId } ?: item.goalId
                item.copy(file = file, title = item.title.trim(), goalId = goal, updatedAt = now, completedAt = if (item.done) item.completedAt ?: now else null)
            }
        }
        put(saved)
        if (saved is Milestone) dao.tasks(saved.workspaceId).filter { it.milestoneId == saved.id && it.goalId != saved.goalId }
            .takeIf { it.isNotEmpty() }?.let { ts -> dao.putTasks(ts.map { it.copy(goalId = saved.goalId, updatedAt = now) }) }
        saved
    }

    private suspend fun put(item: PlanItem) = when (item) {
        is Goal -> dao.put(item); is Milestone -> dao.put(item); is Task -> dao.put(item)
    }

    /** Completes or reopens. Parents with children follow their children and are left alone. */
    suspend fun setDone(item: PlanItem, done: Boolean) = mutate(item.workspaceId) {
        val at = if (done) now else null
        val status = if (done) Status.COMPLETED else Status.IN_PROGRESS
        val live = dao.bundle(item.workspaceId)?.live() ?: return@mutate
        when (item) {
            is Task -> dao.task(item.id)?.let { dao.put(it.copy(done = done, completedAt = at, updatedAt = now)) }
            is Milestone -> dao.milestone(item.id)?.takeIf { !Progress.hasChildren(it, live) }?.let { dao.put(it.copy(status = status, completedAt = at, updatedAt = now)) }
            is Goal -> dao.goal(item.id)?.takeIf { !Progress.hasChildren(it, live) }?.let { dao.put(it.copy(status = status, completedAt = at, updatedAt = now)) }
        }
    }

    /** Moves an item to a new date. Milestone and goal ranges keep their length. */
    suspend fun reschedule(item: PlanItem, to: LocalDate) {
        fun shift(d: LocalDate?, from: LocalDate?) = if (d == null || from == null) d else d.plusDays(ChronoUnit.DAYS.between(from, to))
        when (val i = get(item.type, item.id) ?: return) {
            is Task -> save(
                if (i.date == null && i.deadline != null) i.copy(deadline = to)
                else i.copy(date = to, deadline = i.deadline?.let { if (it < to) to else it }),
            )
            is Milestone -> {
                val from = i.due ?: i.startDate
                save(i.copy(month = YearMonth.from(to), startDate = shift(i.startDate, from), endDate = shift(i.endDate, from), deadline = if (from == null) to else shift(i.deadline, from)))
            }
            is Goal -> {
                val from = i.deadline ?: i.endDate ?: i.startDate
                save(i.copy(startDate = shift(i.startDate, from), endDate = shift(i.endDate, from), deadline = if (from == null) to else shift(i.deadline, from)))
            }
        }
    }

    /** "Delete" keeps the item and its Markdown file in the archive. */
    suspend fun archive(item: PlanItem, withContents: Boolean) = mutate(item.workspaceId) {
        // Distinct per operation so restoring brings back exactly what went together.
        val b = dao.bundle(item.workspaceId) ?: return@mutate
        var stamp = now
        val used = (b.goals + b.milestones + b.tasks).mapNotNull { it.archivedAt }.toSet()
        while (stamp in used) stamp++
        val live = b.live()
        fun milestones(ms: List<Milestone>) = ms.map { it.copy(archivedAt = stamp, updatedAt = now) }
        fun tasks(ts: List<Task>) = ts.map { it.copy(archivedAt = stamp, updatedAt = now) }
        when (item) {
            is Task -> dao.putTasks(tasks(live.tasks.filter { it.id == item.id }))
            is Milestone -> {
                dao.putMilestones(milestones(live.milestones.filter { it.id == item.id }))
                if (withContents) dao.putTasks(tasks(live.tasks.filter { it.milestoneId == item.id }))
            }
            is Goal -> {
                dao.putGoals(live.goals.filter { it.id == item.id }.map { it.copy(archivedAt = stamp, updatedAt = now) })
                if (withContents) {
                    val ms = live.milestones.filter { it.goalId == item.id }
                    val ids = ms.map { it.id }.toSet()
                    dao.putMilestones(milestones(ms))
                    dao.putTasks(tasks(live.tasks.filter { it.goalId == item.id || it.milestoneId in ids }))
                }
            }
        }
    }

    suspend fun restore(item: PlanItem) = mutate(item.workspaceId) {
        val b = dao.bundle(item.workspaceId) ?: return@mutate
        val stamp = get(item.type, item.id)?.archivedAt ?: return@mutate
        dao.putGoals(b.goals.filter { it.archivedAt == stamp }.map { it.copy(archivedAt = null, updatedAt = now) })
        dao.putMilestones(b.milestones.filter { it.archivedAt == stamp }.map { it.copy(archivedAt = null, updatedAt = now) })
        dao.putTasks(b.tasks.filter { it.archivedAt == stamp }.map { it.copy(archivedAt = null, updatedAt = now) })
    }

    suspend fun deleteForever(item: PlanItem) = mutate(item.workspaceId) {
        when (item) {
            is Goal -> { dao.unlinkMilestonesFromGoal(item.id); dao.unlinkTasksFromGoal(item.id); dao.deleteGoal(item.id) }
            is Milestone -> { dao.unlinkTasksFromMilestone(item.id); dao.deleteMilestone(item.id) }
            is Task -> dao.deleteTask(item.id)
        }
    }

    suspend fun savePeriod(ws: String, key: String, focus: String, notes: String) = mutate(ws) {
        dao.put((dao.period(ws, key) ?: Period(ws, key)).copy(focus = focus.trim(), notes = notes.trim(), updatedAt = now))
    }

    companion object {
        fun dirName(name: String): String = name.map { if (it.isLetterOrDigit() || it == '_') it else '-' }.joinToString("")
            .replace(Regex("-+"), "-").trim('-').take(60).ifBlank { "Workspace" }
    }
}
