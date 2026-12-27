package com.agon.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.agon.app.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class UiBase {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    protected val app get() = ApplicationProvider.getApplicationContext<PlannerApp>()

    protected fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(Canvas(b)) }
        File("build/shots").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    protected fun waitText(t: String) = rule.waitUntil(15_000) { Thread.sleep(20); shadowOf(android.os.Looper.getMainLooper()).idle(); rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }

    protected fun seed() = runBlocking {
        val c = app.container; c.ready.await()
        val ws = c.db.dao().workspaces().first(); val today = LocalDate.now(); val r = c.repository
        val g = r.save(Goal(workspaceId = ws.id, title = "Run a marathon", year = today.year, category = "Health", color = "#C85C85", deadline = today.plusDays(4), priority = Priority.HIGH)) as Goal
        val g2 = r.save(Goal(workspaceId = ws.id, title = "Launch the portfolio site", project = true, year = today.year, category = "Career", color = "#3F8F83", startDate = today.minusDays(9))) as Goal
        r.save(Goal(workspaceId = ws.id, title = "Read 24 books", year = today.year, color = "#C98A1B"))
        val m = r.save(Milestone(workspaceId = ws.id, title = "Run 10 km without stopping", goalId = g.id, month = YearMonth.from(today), deadline = today.plusDays(2))) as Milestone
        val m2 = r.save(Milestone(workspaceId = ws.id, title = "Design finished", goalId = g2.id, month = YearMonth.from(today), deadline = today.minusDays(3))) as Milestone
        r.save(Milestone(workspaceId = ws.id, title = "Buy the domain", goalId = g2.id, month = YearMonth.from(today).minusMonths(1), status = Status.COMPLETED))
        suspend fun t(n: String, d: Long, m: Milestone?, done: Boolean = false, time: LocalTime? = null, p: Priority = Priority.MEDIUM) = r.save(Task(workspaceId = ws.id, title = n, date = today.plusDays(d), milestoneId = m?.id, done = done, time = time, priority = p))
        t("Morning run, 5 km", 0, m, true, LocalTime.of(7, 0)); t("Sketch the landing page", 0, m2, false, LocalTime.of(10, 30), Priority.URGENT); t("Call the dentist", 0, null)
        t("Choose typefaces", -2, m2); t("Write case study", -5, m2, true); t("Interval training", 1, m); t("Long run", 3, m); t("Stretch", -8, m, true); t("Review budget", -16, null, true); t("Plan meals", -15, null)
        t("Extra one", 1, m2); t("Extra two", 1, null); t("Extra three", 1, null); t("Extra four", 1, g.let { null })
    }

}

@Config(qualifiers = "w900dp-h420dp-xhdpi")
class LandscapeTest : UiBase() { @Test fun shows() { seed(); waitText("Sketch the landing page"); shot("20-landscape") } }

@Config(qualifiers = "w1100dp-h800dp-mdpi")
class TabletTest : UiBase() { @Test fun shows() { seed(); waitText("Sketch the landing page"); shot("23-tablet"); rule.onNodeWithText("Week").performClick(); waitText("tasks done"); shot("24-tablet-week") } }

@Config(qualifiers = "w320dp-h568dp-xhdpi", fontScale = 1.5f)
class SmallPhoneTest : UiBase() { @Test fun shows() { seed(); waitText("Today, "); shot("21-small"); rule.onNodeWithText("Plans").performClick(); waitText("goals completed"); shot("22-small-plans") } }

@Config(qualifiers = "w392dp-h830dp-xhdpi")
class UiTest : UiBase() {
    @Test fun opensOnTheCurrentMonthAndEveryScreenWorks() {
        rule.onNodeWithText(LocalDate.now().format(com.agon.app.ui.Formats.month)).assertIsDisplayed()
        seed(); waitText("Sketch the landing page"); shot("01-month")
        rule.onNodeWithText("Year").performClick(); shot("02-year")
        rule.onNodeWithText("Week").performClick(); waitText("tasks done"); shot("03-week")
        rule.onNodeWithText("Day").performClick(); waitText("Still open from earlier"); shot("04-day")
        rule.onNodeWithText("Month").performClick()
        rule.onNodeWithContentDescription("Next month").performClick(); rule.onNodeWithContentDescription("Next month").performClick()
        waitText(LocalDate.now().plusMonths(2).format(com.agon.app.ui.Formats.month)); rule.onNodeWithText("Today").performClick()
        waitText("Sketch the landing page")
        rule.onNodeWithContentDescription("Complete Call the dentist").performClick()
        waitText("2 of 3 done")
        rule.onNodeWithText("Sketch the landing page").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); waitText("Mark complete"); shot("05-task")
        rule.onNodeWithContentDescription("Edit").performClick(); waitText("Edit task"); shot("06-edit")
        rule.onNodeWithText("Title").performTextReplacement("Sketch the home page"); rule.onNodeWithText("Save").performClick(); waitText("Sketch the home page")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Plans").performClick(); waitText("Twelve months"); shot("07-goals")
        rule.onNodeWithText("Milestones").performClick(); waitText("January"); shot("08-milestones")
        rule.onNodeWithText("Tasks").performClick(); waitText("Search tasks"); shot("09-tasks")
        rule.onNodeWithText("Goals").performClick(); rule.onAllNodesWithText("Launch the portfolio site")[0].performScrollTo().performClick(); waitText("Add milestone"); shot("10-goal")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Progress").performClick(); waitText("Last eight weeks"); shot("11-progress")
        rule.onNodeWithText("Year").performClick(); waitText("Goals completed"); shot("12-progress-year")
        rule.onNodeWithText("About").performClick(); waitText("Appearance"); shot("13-about")
        rule.onNodeWithText("Made with ❤️ by Ali Hammad").performScrollTo().assertIsDisplayed(); shot("14-attribution")
        rule.onNodeWithText("Ali Hammad", substring = true).performFirstLinkClick()
        val i = shadowOf(rule.activity).nextStartedActivity ?: shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, i.action); assertEquals("https://alihammad-exe.github.io/", i.dataString)
        rule.onNodeWithText("Dark – Midnight").performScrollTo().performClick(); assertTrue(app.container.settings.prefs.value.dark); shot("15-about-dark")
        rule.onNodeWithText("Data and backups").performScrollTo().performClick(); waitText("Linked folder"); shot("16-data")
        rule.onNodeWithText("Back up now").performScrollTo().performClick(); waitText("Restore")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Calendar").performClick(); shot("17-month-dark")
        rule.onNodeWithText("Plans").performClick(); shot("18-goals-dark")
        rule.onNodeWithText("Progress").performClick(); shot("19-progress-dark")
        assertTrue(com.agon.app.data.Settings(app).prefs.value.dark)
    }

    protected fun SemanticsNodeInteraction.performFirstLinkClick() {
        val node = fetchSemanticsNode()
        val text = node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].first()
        val links = text.getLinkAnnotations(0, text.length)
        assertEquals(1, links.size); assertEquals("Ali Hammad", text.substring(links[0].start, links[0].end))
        performFirstLinkClick { true }
    }
}
