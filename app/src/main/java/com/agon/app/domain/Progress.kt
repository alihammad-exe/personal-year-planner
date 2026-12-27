package com.agon.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

data class Tally(val total: Int, val done: Int) {
    val remaining get() = total - done
    val fraction get() = if (total == 0) 0f else done.toFloat() / total
    val percent get() = (fraction * 100).roundToInt()
}

data class PeriodStats(val tasks: Tally, val milestones: Tally, val overdue: Int, val fraction: Float) {
    val percent get() = (fraction * 100).roundToInt()
    val isEmpty get() = tasks.total == 0 && milestones.total == 0
}

data class YearStats(val goals: Tally, val active: Int, val milestones: Tally, val tasks: Tally, val fraction: Float) {
    val percent get() = (fraction * 100).roundToInt()
}

/** Pure progress maths. Every function expects live (non-archived) data. */
object Progress {
    fun of(tasks: List<Task>) = Tally(tasks.size, tasks.count { it.done })

    /** Completed tasks / total tasks; a milestone without tasks is completed by hand. */
    fun milestone(m: Milestone, tasks: List<Task>): Tally {
        val own = tasks.filter { it.milestoneId == m.id }
        return if (own.isEmpty()) Tally(1, if (m.isDone) 1 else 0) else of(own)
    }

    /** Completed milestones / total milestones; falls back to direct tasks, then manual status. */
    fun goal(g: Goal, milestones: List<Milestone>, tasks: List<Task>): Tally {
        val own = milestones.filter { it.goalId == g.id }
        if (own.isNotEmpty()) return Tally(own.size, own.count { it.isDone })
        val direct = tasks.filter { it.goalId == g.id }
        return if (direct.isNotEmpty()) of(direct) else Tally(1, if (g.isDone) 1 else 0)
    }

    fun hasChildren(g: Goal, b: Bundle) = b.milestones.any { it.goalId == g.id } || b.tasks.any { it.goalId == g.id }
    fun hasChildren(m: Milestone, b: Bundle) = b.tasks.any { it.milestoneId == m.id }

    fun week(b: Bundle, start: LocalDate, today: LocalDate): PeriodStats {
        val range = start..start.plusDays(6)
        val tasks = b.tasks.filter { t -> t.day?.let { it in range } == true }
        val t = of(tasks)
        return PeriodStats(t, Tally(0, 0), tasks.count { it.isOverdue(today) }, t.fraction)
    }

    fun month(b: Bundle, month: YearMonth, today: LocalDate): PeriodStats {
        val tasks = b.tasks.filter { t -> t.day?.let { YearMonth.from(it) == month } == true }
        val ms = b.milestones.filter { it.month == month }
        val t = of(tasks)
        val fraction = if (ms.isEmpty()) t.fraction else ms.map { milestone(it, b.tasks).fraction }.average().toFloat()
        return PeriodStats(t, Tally(ms.size, ms.count { it.isDone }), tasks.count { it.isOverdue(today) }, fraction)
    }

    fun year(b: Bundle, year: Int): YearStats {
        val goals = b.goals.filter { it.year == year }
        val ms = b.milestones.filter { it.month.year == year }
        val t = of(b.tasks.filter { it.day?.year == year })
        val done = goals.count { it.isDone }
        val fraction = when {
            goals.isNotEmpty() -> goals.map { goal(it, b.milestones, b.tasks).fraction }.average().toFloat()
            ms.isNotEmpty() -> Tally(ms.size, ms.count { it.isDone }).fraction
            else -> t.fraction
        }
        return YearStats(
            Tally(goals.size, done),
            goals.count { !it.isDone && it.status != Status.ON_HOLD },
            Tally(ms.size, ms.count { it.isDone }), t, fraction,
        )
    }

    /** Brings stored statuses of parents in line with their children. Returns only what changed. */
    fun normalize(b: Bundle, now: Long): Pair<List<Goal>, List<Milestone>> {
        val live = b.live()
        val changedM = live.milestones.mapNotNull { m ->
            val own = live.tasks.filter { it.milestoneId == m.id }
            val target = parentStatus(m.status, own.size, own.count { it.done }) ?: return@mapNotNull null
            m.copy(status = target, completedAt = if (target == Status.COMPLETED) now else null, updatedAt = now)
        }
        val ms = live.milestones.map { m -> changedM.find { it.id == m.id } ?: m }
        val changedG = live.goals.mapNotNull { g ->
            if (!hasChildren(g, live)) return@mapNotNull null
            val tally = goal(g, ms, live.tasks)
            val started = tally.done > 0 || live.tasks.any { it.goalId == g.id && it.done }
            val target = parentStatus(g.status, tally.total, tally.done, started) ?: return@mapNotNull null
            g.copy(status = target, completedAt = if (target == Status.COMPLETED) now else null, updatedAt = now)
        }
        return changedG to changedM
    }

    private fun parentStatus(current: Status, total: Int, done: Int, started: Boolean = done > 0): Status? {
        if (total == 0) return null
        val target = when {
            done == total -> Status.COMPLETED
            current == Status.COMPLETED -> Status.IN_PROGRESS
            current == Status.NOT_STARTED && started -> Status.IN_PROGRESS
            else -> current
        }
        return target.takeIf { it != current }
    }

    /** Periods that have ended and still need their result frozen, so later rescheduling cannot rewrite history. */
    fun closePeriods(bundle: Bundle, today: LocalDate, first: DayOfWeek, now: Long): List<Period> {
        val b = bundle.live()
        val known = b.periods.associateBy { it.key }
        val days = b.tasks.mapNotNull { it.day }
        val keys = buildSet {
            days.forEach {
                add(Periods.weekKey(Periods.weekStart(it, first)))
                add(YearMonth.from(it).toString()); add(it.year.toString())
            }
            b.milestones.forEach { add(it.month.toString()); add(it.month.year.toString()) }
            b.goals.forEach { add(it.year.toString()) }
        }
        return keys.filter { Periods.isValid(it) && known[it]?.closedAt == null && Periods.range(it, first).endInclusive < today }.map { key ->
            val p = known[key] ?: Period(b.workspace.id, key)
            when {
                Periods.isYear(key) -> year(b, key.toInt()).let { p.closed(it.tasks, it.milestones, it.percent, now) }
                Periods.isMonth(key) -> month(b, YearMonth.parse(key), today).let { p.closed(it.tasks, it.milestones, it.percent, now) }
                else -> week(b, Periods.weekStartOf(key, first), today).let { p.closed(it.tasks, it.milestones, it.percent, now) }
            }
        }
    }

    private fun Period.closed(t: Tally, m: Tally, percent: Int, now: Long) = copy(
        closedAt = now, closedTasks = t.total, closedTasksDone = t.done,
        closedMilestones = m.total, closedMilestonesDone = m.done, closedPercent = percent, updatedAt = now,
    )
}
