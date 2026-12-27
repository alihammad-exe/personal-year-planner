package com.agon.app.sync

import com.agon.app.domain.Bundle
import com.agon.app.domain.Goal
import com.agon.app.domain.ItemType
import com.agon.app.domain.Milestone
import com.agon.app.domain.Period
import com.agon.app.domain.PlanItem
import com.agon.app.domain.Periods
import com.agon.app.domain.Progress
import com.agon.app.domain.Task
import com.agon.app.domain.Workspace
import com.agon.app.domain.newId
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Renders a whole workspace to `relative path -> Markdown`. Deterministic for the same data. */
class WorkspaceWriter(private val firstDay: DayOfWeek) {
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
    private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

    fun render(bundle: Bundle): Map<String, String> {
        val b = bundle.live()
        val ctx = Context(b)
        val out = LinkedHashMap<String, String>()
        val periods = b.periods.associateBy { it.key }
        val keys = periodKeys(b)
        out["workspace.md"] = MarkdownDoc.render(MarkdownCodec.toDoc(b.workspace), MarkdownCodec.oneLine(b.workspace.name), "")
        out["README.md"] = readme(b, keys)
        bundle.goals.forEach { out[it.path] = goal(it, ctx) }
        bundle.milestones.forEach { out[it.path] = milestone(it, ctx) }
        bundle.tasks.forEach { out[it.path] = task(it, ctx) }
        keys.forEach { k -> out["${Periods.folder(k)}/$k.md"] = period(periods[k] ?: Period(b.workspace.id, k, updatedAt = b.workspace.createdAt), ctx) }
        return out
    }

    private class Context(val b: Bundle) {
        val goals = b.goals.associateBy { it.id }
        val milestones = b.milestones.associateBy { it.id }
        val milestonesByGoal = b.milestones.groupBy { it.goalId }
        val tasksByMilestone = b.tasks.groupBy { it.milestoneId }
        val tasksByGoal = b.tasks.groupBy { it.goalId }
        val tasksByDay = b.tasks.filter { it.day != null }.groupBy { it.day!! }
    }

    private fun periodKeys(b: Bundle) = sortedSetOf<String>().apply {
        addAll(b.periods.map { it.key })
        b.goals.forEach { add("%04d".format(Locale.ROOT, it.year)) }
        b.milestones.forEach { add(it.month.toString()); add(it.month.year.toString()) }
        b.tasks.mapNotNull { it.day }.forEach {
            add(it.year.toString()); add(YearMonth.from(it).toString()); add(Periods.weekKey(Periods.weekStart(it, firstDay)))
        }
    }.filter(Periods::isValid)

    private fun goal(g: Goal, c: Context): String {
        val ms = c.milestonesByGoal[g.id].orEmpty()
        val direct = c.tasksByGoal[g.id].orEmpty().filter { it.milestoneId == null }
        val gen = buildString {
            append("Year: ${link(g.year.toString(), "Annual/${g.year}.md", g.path)}\n")
            if (ms.isNotEmpty()) {
                append("\n## Milestones\n\n")
                ms.sortedBy { it.month }.forEach { append(check(it, it.isDone, g.path, it.month.format(monthFmt))) }
            }
            if (direct.isNotEmpty()) {
                append("\n## Tasks\n\n")
                direct.forEach { append(check(it, it.done, g.path, taskMeta(it))) }
            }
        }
        return MarkdownDoc.render(MarkdownCodec.toDoc(g, Progress.goal(g, ms, c.tasksByGoal[g.id].orEmpty()).percent), MarkdownCodec.oneLine(g.title), gen)
    }

    private fun milestone(m: Milestone, c: Context): String {
        val tasks = c.tasksByMilestone[m.id].orEmpty()
        val gen = buildString {
            append("Month: ${link(m.month.format(monthFmt), "Monthly/${m.month}.md", m.path)}\n")
            c.goals[m.goalId]?.let { append("\nGoal: ${link(it.title, it.path, m.path)}\n") }
            if (tasks.isNotEmpty()) {
                append("\n## Tasks\n\n")
                tasks.forEach { append(check(it, it.done, m.path, taskMeta(it))) }
            }
        }
        return MarkdownDoc.render(MarkdownCodec.toDoc(m, Progress.milestone(m, tasks).percent), MarkdownCodec.oneLine(m.title), gen)
    }

    private fun task(t: Task, c: Context): String {
        val gen = buildString {
            append("- [${if (t.done) "x" else " "}] Done\n")
            c.milestones[t.milestoneId]?.let { append("\nMilestone: ${link(it.title, it.path, t.path)}\n") }
            c.goals[t.goalId]?.let { append("\nGoal: ${link(it.title, it.path, t.path)}\n") }
            t.day?.let { d -> Periods.weekKey(Periods.weekStart(d, firstDay)).let { append("\nWeek: ${link(it, "Weekly/$it.md", t.path)}\n") } }
        }
        return MarkdownDoc.render(MarkdownCodec.toDoc(t), MarkdownCodec.oneLine(t.title), gen)
    }

    private fun period(p: Period, c: Context): String {
        val key = p.key
        val range = Periods.range(key, firstDay)
        val here = "${Periods.folder(key)}/$key.md"
        val heading: String
        val gen = StringBuilder()
        when {
            Periods.isYear(key) -> {
                heading = "$key annual plan"
                val goals = c.b.goals.filter { it.year.toString() == key }
                gen.append("## Goals\n\n")
                if (goals.isEmpty()) gen.append("No goals yet.\n")
                goals.forEach { gen.append(check(it, it.isDone, here, "${Progress.goal(it, c.milestonesByGoal[it.id].orEmpty(), c.tasksByGoal[it.id].orEmpty()).percent}%")) }
                gen.append("\n## Months\n\n")
                (1..12).map { YearMonth.of(key.toInt(), it) }.forEach { ym ->
                    val ms = c.b.milestones.filter { it.month == ym }
                    val name = ym.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                    val hasFile = ms.isNotEmpty() || c.tasksByDay.keys.any { YearMonth.from(it) == ym } || c.b.periods.any { it.key == ym.toString() }
                    gen.append("- ${if (hasFile) link(name, "Monthly/$ym.md", here) else name}: ${ms.count { it.isDone }} of ${ms.size} milestones\n")
                }
            }
            Periods.isMonth(key) -> {
                val ym = YearMonth.parse(key)
                heading = ym.format(monthFmt)
                val ms = c.b.milestones.filter { it.month == ym }
                gen.append("## Milestones\n\n")
                if (ms.isEmpty()) gen.append("No milestones.\n")
                ms.forEach { m -> gen.append(check(m, m.isDone, here, m.due?.let { "due ${it.format(dayFmt)}" })) }
                val tasks = c.tasksByDay.filterKeys { YearMonth.from(it) == ym }.toSortedMap().values.flatten()
                if (tasks.isNotEmpty()) {
                    gen.append("\n## Tasks\n\n")
                    tasks.forEach { gen.append(check(it, it.done, here, taskMeta(it))) }
                }
            }
            else -> {
                heading = "Week ${key.takeLast(2).toInt()}, ${key.take(4)}"
                gen.append("${range.start.format(dayFmt)} to ${range.endInclusive.format(dayFmt)}\n")
                (0L..6L).map { range.start.plusDays(it) }.forEach { d ->
                    gen.append("\n## ${d.format(dayFmt)}\n\n")
                    val tasks = c.tasksByDay[d].orEmpty()
                    if (tasks.isEmpty()) gen.append("No tasks.\n")
                    tasks.forEach { gen.append(check(it, it.done, here, taskMeta(it))) }
                }
            }
        }
        return MarkdownDoc.render(MarkdownCodec.toDoc(p, range.start, range.endInclusive), heading, gen.toString(), "Focus")
    }

    private fun readme(b: Bundle, keys: List<String>) = buildString {
        append("# ${MarkdownCodec.oneLine(b.workspace.name)}\n\n")
        append("This folder is a complete Year Planner workspace in plain Markdown. Every item has its own file with an ID and ")
        append("relationships in the properties block, so the workspace can be rebuilt from this folder alone.\n\n")
        append("- [Workspace details](workspace.md)\n- `Annual/`: yearly plans and goals\n- `Monthly/`: monthly plans and milestones\n")
        append("- `Weekly/`: weekly schedules\n- `Tasks/`: one file per task\n- `Archive/`: deleted items and conflict copies\n\n")
        append("You can edit descriptions, notes, dates and checkboxes in any editor. Lists between `planner:generated` comments are rebuilt by the app.\n")
        listOf("Years" to keys.filter(Periods::isYear), "Months" to keys.filter(Periods::isMonth), "Weeks" to keys.filter(Periods::isWeek))
            .filter { it.second.isNotEmpty() }
            .forEach { (h, ks) -> append("\n## $h\n\n"); ks.forEach { append("- [$it](${Periods.folder(it)}/$it.md)\n") } }
    }

    private fun taskMeta(t: Task) = listOfNotNull(
        t.date?.format(dayFmt), t.time?.toString(), t.deadline?.let { "due ${it.format(dayFmt)}" }, t.priority.label.lowercase() + " priority",
    ).joinToString(", ")

    private fun check(item: PlanItem, done: Boolean, from: String, meta: String?) =
        "- [${if (done) "x" else " "}] ${link(item.title, item.path, from)}${if (meta.isNullOrBlank()) "" else " ($meta)"}\n"

    private fun link(text: String, to: String, from: String): String {
        val label = MarkdownCodec.oneLine(text).replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")
        val target = "../".repeat(from.count { it == '/' }) + to
        return "[$label](${target.replace("%", "%25").replace(" ", "%20").replace("(", "%28").replace(")", "%29")})"
    }

    companion object {
        private val CHECK = Regex("^\\s*[-*] \\[([ xX])] .*\\]\\(([^)]+)\\.md\\)")

        /** Linked checklist lines as `(type, file) -> checked`. */
        fun checks(generated: List<String>): Map<Pair<ItemType, String>, Boolean> = generated.mapNotNull { line ->
            val m = CHECK.find(line) ?: return@mapNotNull null
            val path = m.groupValues[2].replace("%20", " ").replace("%28", "(").replace("%29", ")").replace("%25", "%")
            val type = ItemType.entries.find { path.substringBeforeLast('/').endsWith(it.folder) } ?: return@mapNotNull null
            (type to path.substringAfterLast('/')) to (m.groupValues[1] != " ")
        }.toMap()

        /** Lines a person typed inside a generated list; they are moved to the notes instead of being overwritten. */
        fun addedLines(base: List<String>, theirs: List<String>): List<String> {
            fun norm(s: String) = s.trim().replace(Regex("^[-*] \\[[xX]]"), "- [ ]")
            val known = base.map(::norm).toSet()
            return theirs.filter { it.isNotBlank() && norm(it) !in known && CHECK.find(it) == null }
        }
    }
}

data class ReadResult(val bundle: Bundle, val warnings: List<String>, val unrecognised: Map<String, String>)

/** Rebuilds a workspace from its Markdown files alone. */
object WorkspaceReader {
    /** Which kind of file a workspace-relative path is. */
    sealed interface Kind {
        data object Workspace : Kind
        data object Readme : Kind
        data class Item(val type: ItemType, val file: String, val archived: Boolean) : Kind
        data class PeriodFile(val key: String) : Kind
        data object Other : Kind
    }

    fun kindOf(path: String): Kind {
        if (path == "workspace.md") return Kind.Workspace
        if (path == "README.md") return Kind.Readme
        if (!path.endsWith(".md")) return Kind.Other
        val dir = path.substringBeforeLast('/', "")
        val file = path.substringAfterLast('/').removeSuffix(".md")
        ItemType.entries.forEach {
            if (dir == it.folder) return Kind.Item(it, file, false)
            if (dir == "Archive/${it.folder.substringAfterLast('/')}") return Kind.Item(it, file, true)
        }
        if (Periods.isValid(file) && Periods.folder(file) == dir) return Kind.PeriodFile(file)
        return Kind.Other
    }

    /** Directories in [paths] that hold a workspace (`""` when the files sit at the top). */
    fun roots(paths: Collection<String>): List<String> {
        val explicit = paths.filter { it == "workspace.md" || it.endsWith("/workspace.md") }.map { it.removeSuffix("workspace.md").trimEnd('/') }
        val implied = paths.mapNotNull { p ->
            Regex("^(?:(.*)/)?(?:Annual|Monthly|Weekly|Tasks|Archive/(?:Goals|Milestones|Tasks))/.*\\.md$").find(p)?.groupValues?.get(1)
        }.distinct().filter { root -> explicit.none { root == it || root.startsWith("$it/") || it.isEmpty() } }
        return (explicit + implied.filter { r -> implied.none { it != r && (it.isEmpty() || r.startsWith("$it/")) } }).distinct().sorted()
    }

    fun read(files: Map<String, String>, dir: String, now: Long): ReadResult {
        val warnings = mutableListOf<String>()
        val other = LinkedHashMap<String, String>()
        fun parse(path: String): MarkdownDoc? = try {
            val doc = MarkdownDoc.parse(files.getValue(path)).resolveDuplicates(null)
            val (safe, bad) = MarkdownCodec.sanitize(doc, null)
            if (bad.isEmpty()) safe else {
                warnings += "$path: could not read ${bad.joinToString()}. The text was kept in the notes."
                val note = "Unreadable values: " + bad.joinToString()
                safe.with(MarkdownDoc.NOTES to listOf(safe[MarkdownDoc.NOTES], note).filter { it.isNotBlank() }.joinToString("\n\n"))
            }
        } catch (e: MalformedMarkdown) {
            warnings += "$path: ${e.message}"
            other[path] = files.getValue(path)
            null
        }

        val ws: Workspace = files["workspace.md"]?.let { parse("workspace.md") }?.let { MarkdownCodec.toWorkspace(it, dir, now) }
            ?: Workspace(name = dir.replace('-', ' '), dirName = dir, createdAt = now, updatedAt = now).also { warnings += "workspace.md is missing; the folder name was used." }
        val ids = mutableSetOf<String>()
        fun MarkdownDoc.unique(path: String): MarkdownDoc {
            val id = this["id"]
            if (id.isBlank() || ids.add(id)) return this
            warnings += "$path: duplicate ID, imported as a separate item."
            return with("id" to newId())
        }
        val goals = mutableListOf<Goal>()
        val milestones = mutableListOf<Milestone>()
        val tasks = mutableListOf<Task>()
        val periods = mutableListOf<Period>()
        files.keys.sorted().forEach { path ->
            when (val kind = kindOf(path)) {
                is Kind.Item -> parse(path)?.unique(path)?.let { d ->
                    val at = if (kind.archived) now else null
                    when (kind.type) {
                        ItemType.GOAL -> goals += MarkdownCodec.toGoal(d, ws.id, kind.file, now).let { it.copy(archivedAt = at?.let { _ -> it.archivedAt ?: at }) }
                        ItemType.MILESTONE -> milestones += MarkdownCodec.toMilestone(d, ws.id, kind.file, now).let { it.copy(archivedAt = at?.let { _ -> it.archivedAt ?: at }) }
                        ItemType.TASK -> tasks += MarkdownCodec.toTask(d, ws.id, kind.file, now).let { it.copy(archivedAt = at?.let { _ -> it.archivedAt ?: at }) }
                    }
                }
                is Kind.PeriodFile -> parse(path)?.let { d ->
                    val p = MarkdownCodec.toPeriod(d, ws.id, kind.key, now)
                    if (p.focus.isNotBlank() || p.notes.isNotBlank() || p.closedAt != null || p.extra.isNotBlank()) periods += p
                }
                Kind.Other -> other[path] = files.getValue(path)
                else -> Unit
            }
        }
        val goalIds = goals.map { it.id }.toSet()
        val msIds = milestones.map { it.id }.toSet()
        milestones.filter { it.goalId != null && it.goalId !in goalIds }.forEach { warnings += "${it.path}: its goal file is missing, so the link was removed." }
        tasks.filter { it.milestoneId != null && it.milestoneId !in msIds || it.goalId != null && it.goalId !in goalIds }.forEach { warnings += "${it.path}: a linked goal or milestone file is missing, so the link was removed." }
        return ReadResult(
            Bundle(
                ws, goals,
                milestones.map { if (it.goalId in goalIds) it else it.copy(goalId = null) },
                tasks.map { t -> t.copy(goalId = t.goalId?.takeIf { it in goalIds }, milestoneId = t.milestoneId?.takeIf { it in msIds }) },
                periods,
            ),
            warnings, other,
        )
    }
}
