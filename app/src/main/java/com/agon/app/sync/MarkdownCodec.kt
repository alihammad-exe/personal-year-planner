package com.agon.app.sync

import com.agon.app.domain.Goal
import com.agon.app.domain.Milestone
import com.agon.app.domain.Period
import com.agon.app.domain.Priority
import com.agon.app.domain.Status
import com.agon.app.domain.Task
import com.agon.app.domain.Workspace
import com.agon.app.domain.newId
import com.agon.app.sync.MarkdownDoc.Companion.DESCRIPTION
import com.agon.app.sync.MarkdownDoc.Companion.EXTRA
import com.agon.app.sync.MarkdownDoc.Companion.NOTES
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** Lossless mapping between planner objects and [MarkdownDoc]. Pure Kotlin, no Android types. */
object MarkdownCodec {
    private const val VERSION = "1"

    private fun Long?.iso() = this?.let { Instant.ofEpochSecond(it).toString() }.orEmpty()
    private fun String.epoch(): Long? = if (isBlank()) null else runCatching { Instant.parse(this).epochSecond }.getOrNull()
        ?: runCatching { LocalDate.parse(take(10)).toEpochDay() * 86400 }.getOrNull()
    private fun Enum<*>.slug() = name.lowercase().replace('_', '-')
    private inline fun <reified E : Enum<E>> String.toEnum(default: E): E =
        enumValues<E>().find { it.slug() == trim().lowercase().replace(' ', '-').replace('_', '-') } ?: default
    private fun String.date(): LocalDate? = if (isBlank()) null else runCatching { LocalDate.parse(trim().take(10)) }.getOrNull()
    private fun String.time(): LocalTime? = if (isBlank()) null else runCatching { LocalTime.parse(trim().padStart(5, '0')) }.getOrNull()
    private fun String.month(): YearMonth? = if (isBlank()) null else runCatching { YearMonth.parse(trim().take(7)) }.getOrNull()
    fun oneLine(s: String) = MarkdownDoc.clean(s).replace('\n', ' ').trim()

    /**
     * Replaces unreadable values with the base value (or blank). The original text is returned so it
     * can be reported and kept rather than vanish.
     */
    fun sanitize(doc: MarkdownDoc, base: MarkdownDoc?): Pair<MarkdownDoc, List<String>> {
        val bad = doc.fields.filter { (k, v) ->
            v.isNotBlank() && when (k) {
                "start", "end", "date", "deadline" -> v.date() == null
                "time" -> v.time() == null
                "month" -> v.month() == null
                "year" -> v.toIntOrNull()?.let { it in 1900..2999 } != true
                "priority" -> Priority.entries.none { it.slug() == v.trim().lowercase() }
                "status" -> Status.entries.none { it.slug() == v.trim().lowercase().replace(' ', '-').replace('_', '-') }
                "done" -> v.trim().lowercase() !in setOf("true", "false", "yes", "no")
                "color" -> !Regex("#[0-9A-Fa-f]{6}").matches(v.trim())
                else -> false
            }
        }
        if (bad.isEmpty()) return doc to emptyList()
        return doc.copy(fields = doc.fields + bad.keys.map { it to base?.get(it).orEmpty() }) to bad.map { "${it.key}: ${it.value}" }
    }

    // ---------- to Markdown ----------

    fun toDoc(w: Workspace) = MarkdownDoc(linkedMapOf(
        "planner" to VERSION, "type" to "workspace", "id" to w.id, "title" to oneLine(w.name), "color" to w.color,
        "archived" to w.archivedAt.iso(), "created" to w.createdAt.iso(), "updated" to w.updatedAt.iso(),
        DESCRIPTION to w.description, NOTES to w.notes, EXTRA to w.extra,
    ))

    fun toDoc(g: Goal, progress: Int? = null) = MarkdownDoc(linkedMapOf(
        "planner" to VERSION, "type" to if (g.project) "project" else "goal", "id" to g.id, "workspace" to g.workspaceId,
        "title" to oneLine(g.title), "year" to g.year.toString(), "category" to oneLine(g.category),
        "start" to g.startDate.s(), "end" to g.endDate.s(), "deadline" to g.deadline.s(),
        "priority" to g.priority.slug(), "color" to g.color, "status" to g.status.slug(), "progress" to progress.s(),
        "completed" to g.completedAt.iso(), "archived" to g.archivedAt.iso(), "created" to g.createdAt.iso(), "updated" to g.updatedAt.iso(),
        DESCRIPTION to g.description, NOTES to g.notes, EXTRA to g.extra,
    ))

    fun toDoc(m: Milestone, progress: Int? = null) = MarkdownDoc(linkedMapOf(
        "planner" to VERSION, "type" to "milestone", "id" to m.id, "workspace" to m.workspaceId, "goal" to m.goalId.orEmpty(),
        "title" to oneLine(m.title), "month" to m.month.toString(),
        "start" to m.startDate.s(), "end" to m.endDate.s(), "deadline" to m.deadline.s(),
        "priority" to m.priority.slug(), "color" to m.color, "status" to m.status.slug(), "progress" to progress.s(),
        "completed" to m.completedAt.iso(), "archived" to m.archivedAt.iso(), "created" to m.createdAt.iso(), "updated" to m.updatedAt.iso(),
        DESCRIPTION to m.description, NOTES to m.notes, EXTRA to m.extra,
    ))

    fun toDoc(t: Task) = MarkdownDoc(linkedMapOf(
        "planner" to VERSION, "type" to "task", "id" to t.id, "workspace" to t.workspaceId, "goal" to t.goalId.orEmpty(),
        "milestone" to t.milestoneId.orEmpty(), "title" to oneLine(t.title), "date" to t.date.s(), "time" to t.time.s(),
        "deadline" to t.deadline.s(), "priority" to t.priority.slug(), "done" to t.done.toString(),
        "completed" to t.completedAt.iso(), "archived" to t.archivedAt.iso(), "created" to t.createdAt.iso(), "updated" to t.updatedAt.iso(),
        DESCRIPTION to t.description, NOTES to t.notes, EXTRA to t.extra,
    ))

    fun toDoc(p: Period, start: LocalDate, end: LocalDate) = MarkdownDoc(linkedMapOf(
        "planner" to VERSION, "type" to typeOf(p.key), "workspace" to p.workspaceId, "period" to p.key,
        "start" to start.toString(), "end" to end.toString(),
        "closed" to p.closedAt.iso(), "closed_tasks" to p.closedTasks.toString(), "closed_tasks_done" to p.closedTasksDone.toString(),
        "closed_milestones" to p.closedMilestones.toString(), "closed_milestones_done" to p.closedMilestonesDone.toString(),
        "closed_percent" to p.closedPercent.toString(), "updated" to p.updatedAt.iso(),
        DESCRIPTION to p.focus, NOTES to p.notes, EXTRA to p.extra,
    ).also { if (p.closedAt == null) it.keys.removeAll { k -> k.startsWith("closed") } })

    private fun typeOf(key: String) = if (key.length == 4) "year" else if ('W' in key) "week" else "month"
    private fun Any?.s() = this?.toString().orEmpty()

    // ---------- from Markdown ----------

    fun toWorkspace(d: MarkdownDoc, dir: String, now: Long) = Workspace(
        id = d["id"].ifBlank { newId() }, name = d["title"].ifBlank { dir }, dirName = dir, description = d[DESCRIPTION],
        notes = d[NOTES], color = d["color"].ifBlank { "#5B6FB5" }, archivedAt = d["archived"].epoch(),
        createdAt = d["created"].epoch() ?: now, updatedAt = d["updated"].epoch() ?: now, extra = d[EXTRA],
    )

    fun toGoal(d: MarkdownDoc, ws: String, file: String, now: Long): Goal {
        val status = d["status"].toEnum(Status.NOT_STARTED)
        return Goal(
            id = d["id"].ifBlank { newId() }, workspaceId = ws, file = file, title = d["title"].ifBlank { file },
            description = d[DESCRIPTION], notes = d[NOTES], project = d["type"] == "project",
            year = d["year"].toIntOrNull() ?: (d["deadline"].date() ?: d["start"].date())?.year ?: Instant.ofEpochSecond(now).atZone(java.time.ZoneOffset.UTC).year,
            category = d["category"], startDate = d["start"].date(), endDate = d["end"].date(), deadline = d["deadline"].date(),
            priority = d["priority"].toEnum(Priority.MEDIUM), color = d["color"].ifBlank { "#5B6FB5" }, status = status,
            completedAt = if (status == Status.COMPLETED) d["completed"].epoch() ?: now else null,
            archivedAt = d["archived"].epoch(), createdAt = d["created"].epoch() ?: now, updatedAt = d["updated"].epoch() ?: now, extra = d[EXTRA],
        )
    }

    fun toMilestone(d: MarkdownDoc, ws: String, file: String, now: Long): Milestone {
        val status = d["status"].toEnum(Status.NOT_STARTED)
        val fallback = d["deadline"].date() ?: d["start"].date() ?: LocalDate.ofEpochDay(now / 86400)
        return Milestone(
            id = d["id"].ifBlank { newId() }, workspaceId = ws, file = file, title = d["title"].ifBlank { file },
            description = d[DESCRIPTION], notes = d[NOTES], goalId = d["goal"].ifBlank { null },
            month = d["month"].month() ?: YearMonth.from(fallback),
            startDate = d["start"].date(), endDate = d["end"].date(), deadline = d["deadline"].date(),
            priority = d["priority"].toEnum(Priority.MEDIUM), color = d["color"], status = status,
            completedAt = if (status == Status.COMPLETED) d["completed"].epoch() ?: now else null,
            archivedAt = d["archived"].epoch(), createdAt = d["created"].epoch() ?: now, updatedAt = d["updated"].epoch() ?: now, extra = d[EXTRA],
        )
    }

    fun toTask(d: MarkdownDoc, ws: String, file: String, now: Long): Task {
        val done = d["done"].trim().lowercase() in setOf("true", "yes")
        return Task(
            id = d["id"].ifBlank { newId() }, workspaceId = ws, file = file, title = d["title"].ifBlank { file },
            description = d[DESCRIPTION], notes = d[NOTES], goalId = d["goal"].ifBlank { null }, milestoneId = d["milestone"].ifBlank { null },
            date = d["date"].date(), time = d["time"].time(), deadline = d["deadline"].date(),
            priority = d["priority"].toEnum(Priority.MEDIUM), done = done,
            completedAt = if (done) d["completed"].epoch() ?: now else null,
            archivedAt = d["archived"].epoch(), createdAt = d["created"].epoch() ?: now, updatedAt = d["updated"].epoch() ?: now, extra = d[EXTRA],
        )
    }

    fun toPeriod(d: MarkdownDoc, ws: String, key: String, now: Long) = Period(
        workspaceId = ws, key = key, focus = d[DESCRIPTION], notes = d[NOTES], closedAt = d["closed"].epoch(),
        closedTasks = d["closed_tasks"].toIntOrNull() ?: 0, closedTasksDone = d["closed_tasks_done"].toIntOrNull() ?: 0,
        closedMilestones = d["closed_milestones"].toIntOrNull() ?: 0, closedMilestonesDone = d["closed_milestones_done"].toIntOrNull() ?: 0,
        closedPercent = d["closed_percent"].toIntOrNull() ?: 0, updatedAt = d["updated"].epoch() ?: now, extra = d[EXTRA],
    )
}
