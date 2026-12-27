package com.agon.app.domain

import java.time.LocalDate
import java.time.LocalTime

enum class Marker { TASK, MILESTONE, DEADLINE }
enum class ActivityState { DONE, OVERDUE, TODAY, UPCOMING }

/** One thing shown on one calendar date. */
data class Activity(
    val date: LocalDate,
    val item: PlanItem,
    val marker: Marker,
    val label: String,
    val color: String,
    val state: ActivityState,
    val priority: Priority,
    val time: LocalTime? = null,
) {
    val key get() = "${item.id}:$label"
}

object Activities {
    fun index(b: Bundle, today: LocalDate): Map<LocalDate, List<Activity>> {
        val goals = b.goals.associateBy { it.id }
        val milestones = b.milestones.associateBy { it.id }
        val out = ArrayList<Activity>()
        fun state(done: Boolean, due: LocalDate?) = when {
            done -> ActivityState.DONE
            due != null && due < today -> ActivityState.OVERDUE
            due == today -> ActivityState.TODAY
            else -> ActivityState.UPCOMING
        }
        b.goals.forEach { g ->
            val due = g.deadline ?: g.endDate
            val st = state(g.isDone, due)
            val kind = if (g.project) "Project" else "Goal"
            g.startDate?.takeIf { it != due }?.let { out += Activity(it, g, Marker.MILESTONE, "$kind starts", g.color, st, g.priority) }
            due?.let { out += Activity(it, g, Marker.DEADLINE, "$kind due", g.color, st, g.priority) }
        }
        b.milestones.forEach { m ->
            val color = colorOf(m, goals, b.workspace)
            val st = state(m.isDone, m.due)
            m.startDate?.takeIf { it != m.due }?.let { out += Activity(it, m, Marker.MILESTONE, "Milestone starts", color, st, m.priority) }
            m.endDate?.takeIf { it != m.deadline && it != m.startDate && m.deadline != null }
                ?.let { out += Activity(it, m, Marker.MILESTONE, "Milestone ends", color, st, m.priority) }
            m.due?.let { out += Activity(it, m, Marker.MILESTONE, "Milestone due", color, st, m.priority) }
        }
        b.tasks.forEach { t ->
            val color = colorOf(t, goals, milestones, b.workspace)
            val st = state(t.done, t.deadline ?: t.date)
            t.date?.let { out += Activity(it, t, Marker.TASK, "Task", color, st, t.priority, t.time) }
            t.deadline?.takeIf { it != t.date }?.let { out += Activity(it, t, Marker.DEADLINE, "Task deadline", color, st, t.priority) }
        }
        return out.sortedWith(
            compareBy<Activity> { it.time ?: LocalTime.MIN }
                .thenBy { it.state == ActivityState.DONE }.thenByDescending { it.priority }.thenBy { it.item.title },
        ).groupBy { it.date }
    }

    fun colorOf(m: Milestone, goals: Map<String, Goal>, ws: Workspace) =
        m.color.ifBlank { goals[m.goalId]?.color ?: ws.color }

    fun colorOf(t: Task, goals: Map<String, Goal>, milestones: Map<String, Milestone>, ws: Workspace) =
        milestones[t.milestoneId]?.let { colorOf(it, goals, ws) } ?: goals[t.goalId]?.color ?: ws.color
}
