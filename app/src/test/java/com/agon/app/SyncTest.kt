package com.agon.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.agon.app.data.*
import com.agon.app.data.db.PlannerDb
import com.agon.app.domain.*
import com.agon.app.sync.*
import kotlinx.coroutines.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** Real database, real files, real ZIPs. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SyncTest {
    @get:Rule val tmp = TemporaryFolder()
    private var day = LocalDate.of(2027, 1, 4)
    private var clock = 1_800_000_000L

    private inner class Rig(name: String) {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), PlannerDb::class.java).build()
        val dao = db.dao()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val local = LocalFileStore(File(tmp.root, "$name/planner"))
        val linked = LocalFileStore(File(tmp.root, "$name/linked").apply { mkdirs() }, "linked")
        var useLinked = false
        val settings = Settings(ApplicationProvider.getApplicationContext())
        val maint = Maintenance(db, { DayOfWeek.MONDAY }, { day }, { clock++ })
        val engine = SyncEngine(db, maint)
        val sync = SyncCoordinator(engine, local, { if (useLinked) linked else null }, scope) {}
        val repo = PlannerRepository(db, maint, engine, settings) {}
        val backup = BackupService(db, engine, sync, local, File(tmp.root, "$name/backups")) { clock }
        suspend fun ok() { sync.syncNow(); assertEquals(emptyList<String>(), sync.status.value.errors) }
        fun edit(store: LocalFileStore, path: String, f: (String) -> String) {
            val file = store.file(path); val before = file.readText(); val after = f(before)
            assertNotEquals("edit changed nothing", before, after)
            file.writeText(after); file.setLastModified(file.lastModified() + 5000)
        }
    }

    private suspend fun Rig.fill(): Workspace {
        val ws = repo.createWorkspace("2027 Planner", "Test")
        val g = repo.save(Goal(workspaceId = ws.id, title = "Run a marathon", year = 2027, category = "Health", deadline = LocalDate.of(2027, 10, 3), color = "#C85C85", notes = "Why: *fun*")) as Goal
        val m1 = repo.save(Milestone(workspaceId = ws.id, title = "Run 10 km", goalId = g.id, month = YearMonth.of(2027, 1), deadline = LocalDate.of(2027, 1, 31))) as Milestone
        repo.save(Milestone(workspaceId = ws.id, title = "Run 21 km", goalId = g.id, month = YearMonth.of(2027, 5)))
        val t1 = repo.save(Task(workspaceId = ws.id, title = "Buy shoes", milestoneId = m1.id, date = LocalDate.of(2027, 1, 5), notes = "Size 43\n- [ ] ask Sam")) as Task
        val t2 = repo.save(Task(workspaceId = ws.id, title = "Run 5 km", milestoneId = m1.id, date = LocalDate.of(2027, 1, 7), time = LocalTime.of(7, 30), priority = Priority.HIGH)) as Task
        repo.save(Task(workspaceId = ws.id, title = "Old idea")).let { repo.archive(it, false) }
        repo.setDone(t1, true)
        repo.reschedule(t2, LocalDate.of(2027, 1, 9))
        repo.save((dao.goal(g.id)!!).copy(deadline = LocalDate.of(2027, 11, 7)))
        repo.savePeriod(ws.id, "2027", "Get outside", "Reflection")
        return dao.workspace(ws.id)!!
    }

    private fun same(a: Bundle, b: Bundle) {
        assertEquals(a.goals.toSet(), b.goals.toSet()); assertEquals(a.milestones.toSet(), b.milestones.toSet())
        assertEquals(a.tasks.toSet(), b.tasks.toSet()); assertEquals(a.periods.toSet(), b.periods.toSet())
    }

    /** The recovery test from the brief. */
    @Test fun exportDeleteAndReconstructFromZip() = runBlocking {
        val r = Rig("a"); val ws = r.fill(); val before = r.dao.bundle(ws.id)!!
        assertEquals(before.goals.single().id, before.tasks.first { it.title == "Buy shoes" }.goalId)
        val out = ByteArrayOutputStream(); r.backup.exportZip(out, listOf(ws.id))
        assertTrue(BackupService.readZip(out.toByteArray().inputStream()).keys.containsAll(listOf("2027-Planner/README.md", "2027-Planner/Weekly/2027-W01.md", "2027-Planner/Archive/Tasks/task-003.md")))
        r.repo.createWorkspace("Other"); r.repo.deleteWorkspace(ws.id); r.ok()
        assertNull(r.dao.bundle(ws.id)); assertFalse(r.local.file("2027-Planner").exists())
        val c = r.backup.scanZip(out.toByteArray().inputStream()).single()
        assertNull(c.existing); assertEquals(emptyList<String>(), c.result.warnings)
        r.backup.import(c, ImportMode.RESTORE)
        same(before, r.dao.bundle(ws.id)!!)
        assertEquals(ws.copy(updatedAt = 0), r.dao.workspace(ws.id)!!.copy(updatedAt = 0))
        // And on a device that has never seen it.
        val n = Rig("b"); n.backup.import(n.backup.scanZip(out.toByteArray().inputStream()).single(), ImportMode.RESTORE)
        same(before, n.dao.bundle(ws.id)!!)
    }

    @Test fun databaseLossIsRepairedFromLocalMarkdown() = runBlocking {
        val r = Rig("a"); val ws = r.fill(); r.ok(); val before = r.dao.bundle(ws.id)!!
        val n = Rig("b"); r.local.root.copyRecursively(n.local.root, true)
        assertTrue(n.engine.sync(n.local).errors.isEmpty())
        same(before, n.dao.bundle(ws.id)!!)
        val again = n.engine.sync(n.local); assertEquals(0, again.written); assertEquals(0, again.pulled)
    }

    @Test fun everyChangeReachesMarkdown() = runBlocking {
        val r = Rig("a"); val ws = r.fill(); r.ok()
        val dir = "2027-Planner"
        assertTrue(r.local.read("$dir/Weekly/2027-W01.md")!!.contains("- [x] [Buy shoes](../Tasks/task-001.md)"))
        assertTrue(r.local.read("$dir/Annual/Goals/goal-001.md")!!.contains("deadline: 2027-11-07"))
        val t = r.dao.tasks(ws.id).first { it.title == "Run 5 km" }
        r.repo.reschedule(t, LocalDate.of(2027, 1, 12)); r.repo.archive(r.dao.tasks(ws.id).first { it.title == "Buy shoes" }, false); r.ok()
        assertTrue(r.local.read("$dir/Weekly/2027-W02.md")!!.contains("Run 5 km"))
        assertNull(r.local.read("$dir/Tasks/task-001.md")); assertNotNull(r.local.read("$dir/Archive/Tasks/task-001.md"))
        r.repo.saveWorkspace(r.dao.workspace(ws.id)!!.copy(name = "Renamed: plan/27")); r.ok()
        assertFalse(r.local.file(dir).exists()); assertNotNull(r.local.read("Renamed-plan-27/Tasks/task-002.md"))
        r.repo.setWorkspaceArchived(ws.id, true); r.ok()
        assertTrue(Regex("archived: \\d").containsMatchIn(r.local.read("Renamed-plan-27/workspace.md")!!))
    }

    @Test fun externalEditsComeBack() = runBlocking {
        val r = Rig("a"); r.useLinked = true; val ws = r.fill(); r.ok()
        val d = "2027-Planner"
        r.edit(r.linked, "$d/Tasks/task-002.md") { it.replace("# Run 5 km", "# Run 6 km").replace("deadline:\n", "deadline: 2027-01-20\ntags: [run]\n").replace("<!-- planner:notes -->\n", "<!-- planner:notes -->\nTake water\n") }
        r.edit(r.linked, "$d/Weekly/2027-W01.md") { it.replace("- [ ] [Run 5 km]", "- [x] [Run 5 km]").replace("<!-- /planner:generated -->", "- [ ] Stretch daily\n<!-- /planner:generated -->") }
        r.linked.write("$d/Tasks/quick idea.md", "# Call the club\n\nAsk about Tuesday")
        r.ok()
        val t = r.dao.tasks(ws.id).first { it.file == "task-002" }
        assertEquals("Run 6 km", t.title); assertEquals(LocalDate.of(2027, 1, 20), t.deadline); assertEquals("Take water", t.notes); assertTrue(t.done); assertEquals("tags: [run]", t.extra)
        assertEquals(Status.COMPLETED, r.dao.milestones(ws.id).first().status)
        assertEquals("- [ ] Stretch daily", r.dao.period(ws.id, "2027-W01")!!.notes)
        val q = r.dao.tasks(ws.id).first { it.file == "quick idea" }; assertEquals("Call the club", q.title); assertEquals("Ask about Tuesday", q.notes)
        assertEquals(r.linked.read("$d/Tasks/task-002.md"), r.local.read("$d/Tasks/task-002.md"))
        assertTrue(r.sync.status.value.conflicts.isEmpty())
        r.linked.file("$d/Tasks/task-001.md").delete(); r.ok(); assertNotNull(r.linked.read("$d/Tasks/task-001.md"))
    }

    @Test fun conflictsKeepBothVersions() = runBlocking {
        val r = Rig("a"); val ws = r.fill(); r.ok(); val p = "2027-Planner/Tasks/task-001.md"
        r.edit(r.local, p) { it.replace("Size 43", "Size 44") }
        r.repo.save(r.dao.tasks(ws.id).first { it.file == "task-001" }.copy(notes = "Size 45")); r.ok()
        assertEquals("Size 45", r.dao.tasks(ws.id).first { it.file == "task-001" }.notes)
        assertTrue(r.local.read(r.sync.status.value.conflicts.single())!!.contains("Size 44"))
    }

    @Test fun damagedFilesNeverDamageData() = runBlocking {
        val r = Rig("a"); val ws = r.fill(); r.ok(); val before = r.dao.bundle(ws.id)!!
        val full = r.local.read("2027-Planner/Tasks/task-001.md")!!
        r.local.file("2027-Planner/Tasks/task-001.md").writeText("")                                   // emptied
        val rec = r.dao.records("local").first { it.path.endsWith("task-002.md") }
        r.dao.put(rec.copy(hash = "pending:" + rec.hash, stamp = "")); r.local.file(rec.path).writeText(rec.content.take(rec.content.length - 60)) // power cut while writing
        r.edit(r.local, "2027-Planner/Annual/Goals/goal-001.md") { it.replaceFirst("---\n\n#", "\n\n#") }  // broken properties
        r.edit(r.local, "2027-Planner/Monthly/Milestones/milestone-001.md") { it.replace("deadline: 2027-01-31", "deadline: 2027-02-31") }
        r.ok()
        same(before.copy(milestones = emptyList()), r.dao.bundle(ws.id)!!.copy(milestones = emptyList()))
        assertEquals(LocalDate.of(2027, 1, 31), r.dao.milestones(ws.id).first { it.file == "milestone-001" }.deadline)
        assertEquals(full, r.local.read("2027-Planner/Tasks/task-001.md")); assertEquals(rec.content, r.local.read(rec.path))
        assertEquals(2, r.sync.status.value.conflicts.size)
    }

    @Test fun failedWriteIsRetried() = runBlocking {
        val r = Rig("a"); val ws = r.fill(); r.ok()
        var broken = true
        val flaky = object : FileStore by r.local { override fun write(path: String, text: String): String { if (broken) throw java.io.IOException("disk full"); return r.local.write(path, text) } }
        r.repo.save(r.dao.goals(ws.id).single().copy(title = "Run two"))
        assertTrue(r.engine.sync(flaky).errors.isNotEmpty()); assertEquals("Run two", r.dao.goals(ws.id).single().title)
        broken = false; assertTrue(r.engine.sync(flaky).errors.isEmpty())
        assertTrue(r.local.read("2027-Planner/Annual/Goals/goal-001.md")!!.contains("title: \"Run two\""))
    }

    @Test fun workspacesStaySeparateAndReplaceMakesABackup() = runBlocking {
        val r = Rig("a"); val ws = r.fill(); val other = r.repo.createWorkspace("2027 Planner"); assertEquals("2027-Planner-2", other.dirName)
        r.repo.save(Task(workspaceId = other.id, title = "Only here")); val out = ByteArrayOutputStream(); r.backup.exportZip(out)
        val before = r.dao.bundle(ws.id)!!; assertEquals(1, r.dao.tasks(other.id).size); assertTrue(before.tasks.none { it.title == "Only here" })
        val found = r.backup.scanZip(out.toByteArray().inputStream()); assertEquals(2, found.size)
        val copy = r.backup.import(found.first { it.existing?.id == ws.id }, ImportMode.COPY)
        val b = r.dao.bundle(copy.id)!!; assertNotEquals(ws.id, copy.id); assertEquals(3, b.tasks.size)
        assertEquals(b.goals.single().id, b.milestones.first().goalId); assertEquals(b.milestones.first().id, b.tasks.first { it.title == "Buy shoes" }.milestoneId)
        r.repo.deleteForever(r.dao.tasks(ws.id).first { it.title == "Buy shoes" })
        r.backup.import(r.backup.scanZip(out.toByteArray().inputStream()).first { it.existing?.id == ws.id }, ImportMode.REPLACE)
        same(before, r.dao.bundle(ws.id)!!); assertEquals(1, r.backup.backups().size)
        val x = r.backup.createBackup("Year-Planner"); val y = r.backup.createBackup("Year-Planner"); assertNotEquals(x, y)
    }

    @Test fun linkingAnOldFolderAfterReinstallBringsItBack() = runBlocking {
        val r = Rig("a"); r.useLinked = true; val ws = r.fill(); r.ok(); val before = r.dao.bundle(ws.id)!!
        val n = Rig("b"); n.repo.createWorkspace("2027 Planner"); n.ok()
        r.linked.root.copyRecursively(n.linked.root, true); n.useLinked = true; n.ok()
        same(before, n.dao.bundle(ws.id)!!); assertEquals(setOf("2027-Planner", "2027-Planner-2"), n.dao.workspaces().map { it.dirName }.toSet())
        n.ok(); assertEquals(2, n.dao.workspaces().size); assertNotNull(n.local.read("2027-Planner/Tasks/task-001.md"))
    }

    @Test fun historySurvivesRescheduling() = runBlocking {
        val r = Rig("a"); val ws = r.fill(); day = LocalDate.of(2027, 1, 13)
        r.repo.reschedule(r.dao.tasks(ws.id).first { it.title == "Run 5 km" }, LocalDate.of(2027, 1, 14))
        val p = r.dao.period(ws.id, "2027-W01")!!; assertEquals(2, p.closedTasks); assertEquals(1, p.closedTasksDone); assertEquals(50, p.closedPercent)
        r.ok(); assertTrue(r.local.read("2027-Planner/Weekly/2027-W01.md")!!.contains("closed_percent: 50"))
    }

    @Test fun archiveCascadeRestoresTogether() = runBlocking {
        val r = Rig("a"); val ws = r.fill(); val before = r.dao.bundle(ws.id)!!.live(); val g = before.goals.single()
        r.repo.archive(g, true); assertEquals(0, r.dao.bundle(ws.id)!!.live().tasks.size)
        r.repo.restore(g); val after = r.dao.bundle(ws.id)!!.live(); assertEquals(before.tasks.size, after.tasks.size); assertEquals(before.milestones.size, after.milestones.size)
    }

    @Test fun reminderText() {
        val t = Task(workspaceId = "w", title = "Pay rent", date = LocalDate.of(2027, 1, 1), deadline = LocalDate.of(2027, 1, 5))
        val b = Bundle(Workspace(id = "w", name = "W", dirName = "W"), tasks = listOf(t))
        assertEquals(listOf(2, 4), com.agon.app.reminders.ReminderContent.daily(listOf(b), LocalDate.of(2027, 1, 4), Prefs()).map { it.id })
        assertEquals(listOf(3, 4), com.agon.app.reminders.ReminderContent.daily(listOf(b), LocalDate.of(2027, 1, 6), Prefs()).map { it.id })
    }
}
