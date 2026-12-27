package com.agon.app.domain

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.UUID

enum class Priority(val label: String) { LOW("Low"), MEDIUM("Medium"), HIGH("High"), URGENT("Urgent") }

enum class Status(val label: String) {
    NOT_STARTED("Not started"), IN_PROGRESS("In progress"), ON_HOLD("On hold"), COMPLETED("Completed")
}

enum class ItemType(val label: String, val folder: String, val prefix: String) {
    GOAL("Goal", "Annual/Goals", "goal"),
    MILESTONE("Milestone", "Monthly/Milestones", "milestone"),
    TASK("Task", "Tasks", "task"),
}

fun newId(): String = UUID.randomUUID().toString()

fun nowSeconds(): Long = System.currentTimeMillis() / 1000

/** Anything that owns a Markdown file. Timestamps are epoch seconds. */
sealed interface PlanItem {
    val id: String
    val workspaceId: String
    val file: String
    val title: String
    val description: String
    val notes: String
    val archivedAt: Long?
    val type: ItemType
    val path: String
        get() = (if (archivedAt != null) "Archive/${type.folder.substringAfterLast('/')}" else type.folder) + "/$file.md"
}

@Entity(tableName = "workspaces")
data class Workspace(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val dirName: String,
    val description: String = "",
    val notes: String = "",
    val color: String = "#5B6FB5",
    val archivedAt: Long? = null,
    val createdAt: Long = nowSeconds(),
    val updatedAt: Long = nowSeconds(),
    /** Front-matter properties added in other editors, kept verbatim. */
    val extra: String = "",
)

@Entity(tableName = "goals", indices = [Index("workspaceId")])
data class Goal(
    @PrimaryKey override val id: String = newId(),
    override val workspaceId: String,
    override val file: String = "",
    override val title: String,
    override val description: String = "",
    override val notes: String = "",
    val year: Int,
    val project: Boolean = false,
    val category: String = "",
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val deadline: LocalDate? = null,
    val priority: Priority = Priority.MEDIUM,
    val color: String = "#5B6FB5",
    val status: Status = Status.NOT_STARTED,
    val completedAt: Long? = null,
    override val archivedAt: Long? = null,
    val createdAt: Long = nowSeconds(),
    val updatedAt: Long = nowSeconds(),
    val extra: String = "",
) : PlanItem {
    override val type get() = ItemType.GOAL
    val isDone get() = status == Status.COMPLETED
}

@Entity(tableName = "milestones", indices = [Index("workspaceId")])
data class Milestone(
    @PrimaryKey override val id: String = newId(),
    override val workspaceId: String,
    override val file: String = "",
    override val title: String,
    override val description: String = "",
    override val notes: String = "",
    val goalId: String? = null,
    val month: YearMonth,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val deadline: LocalDate? = null,
    val priority: Priority = Priority.MEDIUM,
    /** Empty means "use the goal's colour". */
    val color: String = "",
    val status: Status = Status.NOT_STARTED,
    val completedAt: Long? = null,
    override val archivedAt: Long? = null,
    val createdAt: Long = nowSeconds(),
    val updatedAt: Long = nowSeconds(),
    val extra: String = "",
) : PlanItem {
    override val type get() = ItemType.MILESTONE
    val isDone get() = status == Status.COMPLETED
    val due: LocalDate? get() = deadline ?: endDate
}

@Entity(tableName = "tasks", indices = [Index("workspaceId")])
data class Task(
    @PrimaryKey override val id: String = newId(),
    override val workspaceId: String,
    override val file: String = "",
    override val title: String,
    override val description: String = "",
    override val notes: String = "",
    val goalId: String? = null,
    val milestoneId: String? = null,
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val deadline: LocalDate? = null,
    val priority: Priority = Priority.MEDIUM,
    val done: Boolean = false,
    val completedAt: Long? = null,
    override val archivedAt: Long? = null,
    val createdAt: Long = nowSeconds(),
    val updatedAt: Long = nowSeconds(),
    val extra: String = "",
) : PlanItem {
    override val type get() = ItemType.TASK

    /** The day this task is counted on: scheduled date, otherwise its deadline. */
    val day: LocalDate? get() = date ?: deadline
    fun isOverdue(today: LocalDate) = !done && (deadline ?: date)?.isBefore(today) == true
}

/** Focus, reflection and frozen end-of-period result for a year, month or week. */
@Entity(tableName = "periods", primaryKeys = ["workspaceId", "key"])
data class Period(
    val workspaceId: String,
    /** 2027, 2027-01 or 2027-W01 */
    val key: String,
    val focus: String = "",
    val notes: String = "",
    val closedAt: Long? = null,
    val closedTasks: Int = 0,
    val closedTasksDone: Int = 0,
    val closedMilestones: Int = 0,
    val closedMilestonesDone: Int = 0,
    val closedPercent: Int = 0,
    val updatedAt: Long = nowSeconds(),
    val extra: String = "",
)

/** What was last written to (or read from) a file store. The base for three-way merges. */
@Entity(tableName = "sync_records", primaryKeys = ["store", "path"])
data class SyncRecord(
    val store: String,
    val path: String,
    val workspaceId: String,
    val hash: String,
    val stamp: String,
    val content: String,
)

/** All data of one workspace, including archived items. */
data class Bundle(
    val workspace: Workspace,
    val goals: List<Goal> = emptyList(),
    val milestones: List<Milestone> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val periods: List<Period> = emptyList(),
) {
    fun live() = copy(
        goals = goals.filter { it.archivedAt == null },
        milestones = milestones.filter { it.archivedAt == null },
        tasks = tasks.filter { it.archivedAt == null },
    )

    fun withNewIds(name: String = workspace.name): Bundle {
        val ws = newId()
        val g = goals.associate { it.id to newId() }
        val m = milestones.associate { it.id to newId() }
        return Bundle(
            workspace.copy(id = ws, name = name),
            goals.map { it.copy(id = g.getValue(it.id), workspaceId = ws) },
            milestones.map { it.copy(id = m.getValue(it.id), workspaceId = ws, goalId = g[it.goalId]) },
            tasks.map { it.copy(id = newId(), workspaceId = ws, goalId = g[it.goalId], milestoneId = m[it.milestoneId]) },
            periods.map { it.copy(workspaceId = ws) },
        )
    }
}

object Periods {
    fun weekStart(date: LocalDate, first: DayOfWeek): LocalDate =
        date.minusDays(((date.dayOfWeek.value - first.value + 7) % 7).toLong())

    /** ISO week number of the week's midpoint, so Monday weeks match ISO 8601 exactly. */
    fun weekKey(start: LocalDate): String {
        val mid = start.plusDays(3)
        val iso = java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR
        val year = mid.get(java.time.temporal.IsoFields.WEEK_BASED_YEAR)
        return "%04d-W%02d".format(java.util.Locale.ROOT, year, mid.get(iso))
    }

    fun weekStartOf(key: String, first: DayOfWeek): LocalDate {
        val (y, w) = key.split("-W").map { it.toInt() }
        val monday = LocalDate.of(y, 1, 4).with(DayOfWeek.MONDAY).plusWeeks((w - 1).toLong())
        // Sunday weeks begin the day before the ISO Monday, keeping midpoints in the same ISO week.
        return if (first == DayOfWeek.MONDAY) monday else monday.minusDays(((8 - first.value) % 7).toLong())
    }

    private val YEAR = Regex("\\d{4}")
    private val MONTH = Regex("\\d{4}-(0[1-9]|1[0-2])")
    private val WEEK = Regex("\\d{4}-W(0[1-9]|[1-4]\\d|5[0-3])")
    fun isYear(k: String) = YEAR.matches(k)
    fun isMonth(k: String) = MONTH.matches(k)
    fun isWeek(k: String) = WEEK.matches(k)
    fun isValid(k: String) = isYear(k) || isMonth(k) || isWeek(k)

    fun range(key: String, first: DayOfWeek): ClosedRange<LocalDate> = when {
        isYear(key) -> LocalDate.of(key.toInt(), 1, 1)..LocalDate.of(key.toInt(), 12, 31)
        isMonth(key) -> YearMonth.parse(key).let { it.atDay(1)..it.atEndOfMonth() }
        else -> weekStartOf(key, first).let { it..it.plusDays(6) }
    }

    fun folder(key: String) = if (isYear(key)) "Annual" else if (isMonth(key)) "Monthly" else "Weekly"
}
