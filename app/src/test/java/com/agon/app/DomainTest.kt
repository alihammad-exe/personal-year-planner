package com.agon.app

import com.agon.app.domain.*
import com.agon.app.sync.*
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** Pure tests: no Android, no database. */
class DomainTest {
    private val nasty = "Line 1  \n\n## Notes\n- [x] mine\n---\nid: fake\n<!-- /planner:notes -->\n<!-- planner:generated -->\n<!-- \\planner:notes -->\nNote: \n  ünïcode 🎯\n"

    @Test fun weekKeysMatchIsoForMondayWeeks() {
        var d = LocalDate.of(2020, 1, 1)
        while (d.year < 2036) {
            val start = Periods.weekStart(d, DayOfWeek.MONDAY)
            val iso = "%04d-W%02d".format(d.get(java.time.temporal.IsoFields.WEEK_BASED_YEAR), d.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR))
            assertEquals(iso, Periods.weekKey(start))
            for (first in listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY)) {
                val s = Periods.weekStart(d, first)
                assertEquals(first, s.dayOfWeek)
                assertTrue(d in s..s.plusDays(6))
                assertEquals("$d $first", s, Periods.weekStartOf(Periods.weekKey(s), first))
            }
            d = d.plusDays(1)
        }
    }

    @Test fun taskRoundTripsWithHostileText() {
        val t = Task(workspaceId = "w", file = "task-001", title = "He said \"hi\": # not a comment \\ [x](y) - 🎯", description = nasty, notes = nasty + nasty,
            goalId = "g", milestoneId = "m", date = LocalDate.of(2027, 1, 4), time = LocalTime.of(9, 5), deadline = LocalDate.of(2027, 2, 28),
            priority = Priority.URGENT, done = true, completedAt = 1_800_000_000, extra = "tags:\n  - deep\n  - work\naliases: [a, b]")
        val b = Bundle(Workspace(id = "w", name = "W", dirName = "W"), tasks = listOf(t))
        val text = WorkspaceWriter(DayOfWeek.MONDAY).render(b).getValue("Tasks/task-001.md")
        assertEquals(t, MarkdownCodec.toTask(MarkdownDoc.parse(text).resolveDuplicates(null), "w", "task-001", 0))
        assertEquals(t, MarkdownCodec.toTask(MarkdownDoc.parse(text.replace("\n", "\r\n")).resolveDuplicates(null), "w", "task-001", 0))
    }

    @Test fun wholeWorkspaceRoundTrips() {
        val b = sample()
        val files = WorkspaceWriter(DayOfWeek.MONDAY).render(b)
        val r = WorkspaceReader.read(files, "Plan", 0)
        assertEquals(emptyList<String>(), r.warnings)
        assertEquals(emptyMap<String, String>(), r.unrecognised)
        assertEquals(b.workspace, r.bundle.workspace)
        assertEquals(b.goals, r.bundle.goals)
        assertEquals(b.milestones, r.bundle.milestones)
        assertEquals(b.tasks.toSet(), r.bundle.tasks.toSet())
        assertEquals(b.periods, r.bundle.periods)
        for (p in listOf("README.md", "workspace.md", "Annual/2027.md", "Annual/Goals/goal-001.md", "Monthly/2027-01.md", "Weekly/2027-W01.md", "Tasks/task-001.md", "Archive/Tasks/task-002.md")) assertTrue(p, p in files)
        // Every relative link points at a file that exists.
        files.forEach { (path, text) ->
            Regex("\\]\\(([^)]+\\.md)\\)").findAll(text).forEach { m ->
                val target = java.nio.file.Paths.get(path).resolveSibling(m.groupValues[1]).normalize().toString()
                assertTrue("$path -> $target", target in files)
            }
        }
    }

    private fun sample(): Bundle {
        val g = Goal(id = "g", workspaceId = "w", file = "goal-001", title = "Write a book", year = 2027, description = nasty, project = true, deadline = LocalDate.of(2027, 12, 1), createdAt = 5, updatedAt = 6)
        val m = Milestone(id = "m", workspaceId = "w", file = "milestone-001", title = "Outline (draft) [v1]", goalId = "g", month = YearMonth.of(2027, 1), deadline = LocalDate.of(2027, 1, 31), status = Status.IN_PROGRESS)
        val t = Task(id = "t", workspaceId = "w", file = "task-001", title = "Chapters", goalId = "g", milestoneId = "m", date = LocalDate.of(2027, 1, 5), done = true, completedAt = 9)
        val t2 = Task(id = "t2", workspaceId = "w", file = "task-002", title = "Old", archivedAt = 77)
        return Bundle(Workspace(id = "w", name = "Plan", dirName = "Plan", notes = nasty), listOf(g), listOf(m), listOf(t, t2),
            listOf(Period("w", "2027", "Focus!", nasty), Period("w", "2027-W01", closedAt = 99, closedTasks = 4, closedTasksDone = 3, closedPercent = 75)))
    }

    @Test fun looseTextAndMissingMarkersAreKept() {
        val d = MarkdownDoc.parse("# Buy paint\n\nBlue, two litres\n\n## Description\nFor the hall\n\n## Notes\nAsk Sam\n\n## Shops\nCorner store")
        val t = MarkdownCodec.toTask(d.resolveDuplicates(null), "w", "paint", 0)
        assertEquals("Buy paint", t.title); assertEquals("For the hall", t.description)
        assertTrue(t.notes.contains("Ask Sam") && t.notes.contains("Blue, two litres") && t.notes.contains("## Shops\nCorner store"))
    }

    @Test fun mergeCombinesFieldsAndFlagsRealConflicts() {
        val base = MarkdownDoc(mapOf("title" to "A", "deadline" to "2027-01-01", "@notes" to "n"))
        val ours = base.with("title" to "B")
        val ok = Merger.merge(base, ours, base.with("deadline" to "2027-02-01"))
        assertFalse(ok.conflict); assertEquals("B", ok.doc["title"]); assertEquals("2027-02-01", ok.doc["deadline"])
        val bad = Merger.merge(base, ours, base.with("title" to "C"))
        assertTrue(bad.conflict); assertEquals("B", bad.doc["title"])
    }

    @Test fun progressFormulas() {
        val b = sample().live()
        assertEquals(Tally(1, 1), Progress.milestone(b.milestones[0], b.tasks))
        val (goals, ms) = Progress.normalize(b, 50)
        assertEquals(Status.COMPLETED, ms.single().status); assertEquals(Status.COMPLETED, goals.single().status)
        val more = b.copy(goals = goals, milestones = ms, tasks = b.tasks + b.tasks[0].copy(id = "x", done = false))
        assertEquals(50, Progress.milestone(more.milestones[0], more.tasks).percent)
        val again = Progress.normalize(more, 60)
        assertEquals(Status.IN_PROGRESS, again.second.single().status); assertEquals(Status.IN_PROGRESS, again.first.single().status)
        assertEquals(0, Progress.goal(more.goals[0], again.second, more.tasks).percent)
        assertEquals(Tally(1, 1), Progress.week(b, LocalDate.of(2027, 1, 4), LocalDate.of(2027, 2, 1)).tasks)
    }
}
