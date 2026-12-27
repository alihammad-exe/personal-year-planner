package com.agon.app.ui.progress

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agon.app.domain.Periods
import com.agon.app.domain.Progress
import com.agon.app.domain.Tally
import com.agon.app.ui.CalendarMode
import com.agon.app.ui.Formats
import com.agon.app.ui.PlanState
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.components.Bar
import com.agon.app.ui.components.BarChart
import com.agon.app.ui.components.ChartBar
import com.agon.app.ui.components.EmptyText
import com.agon.app.ui.components.ItemActions
import com.agon.app.ui.components.Ring
import com.agon.app.ui.components.SectionTitle
import com.agon.app.ui.components.Segments
import com.agon.app.ui.edit.Field
import com.agon.app.ui.theme.itemColor
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

private val Scales = listOf(CalendarMode.WEEK, CalendarMode.MONTH, CalendarMode.YEAR)

private fun keyOf(d: LocalDate, scale: CalendarMode, first: DayOfWeek) = when (scale) {
    CalendarMode.YEAR -> "${d.year}"
    CalendarMode.MONTH -> YearMonth.from(d).toString()
    else -> Periods.weekKey(Periods.weekStart(d, first))
}

private fun move(d: LocalDate, scale: CalendarMode, by: Long): LocalDate = when (scale) {
    CalendarMode.YEAR -> d.plusYears(by); CalendarMode.MONTH -> d.plusMonths(by); else -> d.plusWeeks(by)
}

/** One period reduced to what the screen shows. */
private data class Summary(val fraction: Float, val tasks: Tally, val milestones: Tally, val overdue: Int, val empty: Boolean)

private fun summary(p: PlanState, d: LocalDate, scale: CalendarMode, first: DayOfWeek): Summary = when (scale) {
    CalendarMode.YEAR -> Progress.year(p.bundle, d.year).let { y -> Summary(y.fraction, y.tasks, y.milestones, p.bundle.tasks.count { it.day?.year == d.year && it.isOverdue(p.today) }, y.goals.total + y.milestones.total + y.tasks.total == 0) }
    CalendarMode.MONTH -> Progress.month(p.bundle, YearMonth.from(d), p.today).let { Summary(it.fraction, it.tasks, it.milestones, it.overdue, it.isEmpty) }
    else -> Progress.week(p.bundle, Periods.weekStart(d, first), p.today).let { Summary(it.fraction, it.tasks, it.milestones, it.overdue, it.isEmpty) }
}

@Composable
fun ProgressScreen(vm: PlannerViewModel, actions: ItemActions) {
    val plan by vm.plan.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val p = plan
    if (p == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    var scale by rememberSaveable { mutableStateOf(CalendarMode.WEEK) }
    var epoch by rememberSaveable { mutableStateOf(p.today.toEpochDay()) }
    val date = LocalDate.ofEpochDay(epoch)
    val first = prefs.firstDay
    val key = keyOf(date, scale, first)
    val s = remember(p, date, scale, first) { summary(p, date, scale, first) }
    val accent = itemColor(p.ws.color)
    fun go(d: LocalDate) { epoch = d.toEpochDay() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 32.dp)) {
        Segments(Scales, scale, { it.label }) { scale = it }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (scale) { CalendarMode.YEAR -> "${date.year}"; CalendarMode.MONTH -> date.format(Formats.month); else -> Formats.week(Periods.weekStart(date, first)) },
                Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (key != keyOf(p.today, scale, first)) TextButton({ go(p.today) }) { Text("Now") }
            IconButton({ go(move(date, scale, -1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous ${scale.label.lowercase()}") }
            IconButton({ go(move(date, scale, 1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next ${scale.label.lowercase()}") }
        }
        val closed = p.bundle.periods.find { it.key == key && it.closedAt != null }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
            Ring(s.fraction, accent, Modifier.size(124.dp), 12.dp) { Text("${(s.fraction * 100).roundToInt()}%", style = MaterialTheme.typography.headlineMedium) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                if (scale == CalendarMode.YEAR) {
                    val y = Progress.year(p.bundle, date.year)
                    Stat("Goals completed", "${y.goals.done} of ${y.goals.total}"); Stat("Goals active", "${y.active}")
                }
                if (scale != CalendarMode.WEEK) { Stat("Milestones done", "${s.milestones.done} of ${s.milestones.total}"); Stat("Milestones left", "${s.milestones.remaining}") }
                Stat("Tasks done", "${s.tasks.done} of ${s.tasks.total}")
                if (scale == CalendarMode.WEEK) Stat("Tasks left", "${s.tasks.remaining}")
                Stat("Overdue", "${s.overdue}", if (s.overdue > 0) MaterialTheme.colorScheme.error else null)
            }
        }
        if (closed != null) Text(
            "When this ${scale.label.lowercase()} ended: ${closed.closedPercent}%, ${closed.closedTasksDone} of ${closed.closedTasks} tasks" + (if (closed.closedMilestones > 0) ", ${closed.closedMilestonesDone} of ${closed.closedMilestones} milestones" else "") + ".",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PeriodNotes(p, key, "What matters most this ${scale.label.lowercase()}?", vm)

        // Chart: eight weeks, the twelve months of the year, or five years around the chosen one.
        val points = remember(date, scale) {
            when (scale) {
                CalendarMode.YEAR -> (-4L..0L).map { date.plusYears(it) }
                CalendarMode.MONTH -> (1..12).map { LocalDate.of(date.year, it, 1) }
                else -> (-7L..0L).map { date.plusWeeks(it) }
            }
        }
        val bars = remember(p, points, first) {
            points.map { d ->
                val x = summary(p, d, scale, first)
                val k = keyOf(d, scale, first)
                val frozen = p.bundle.periods.find { it.key == k && it.closedAt != null }
                // Work that was moved out of a finished period still counts in its history.
                val value = if (x.empty && frozen != null) frozen.closedPercent / 100f else x.fraction
                val label = when (scale) {
                    CalendarMode.YEAR -> "${d.year}"
                    CalendarMode.MONTH -> d.month.getDisplayName(TextStyle.NARROW, Locale.getDefault())
                    else -> Periods.weekStart(d, first).let { "${it.dayOfMonth}/${it.monthValue}" }
                }
                ChartBar(label, value, k == key, x.empty && (frozen == null || frozen.closedTasks + frozen.closedMilestones == 0))
            }
        }
        SectionTitle(when (scale) { CalendarMode.YEAR -> "Last five years"; CalendarMode.MONTH -> "Months of ${date.year}"; else -> "Last eight weeks" }, Modifier.padding(top = 12.dp))
        BarChart(bars, accent, accent.copy(alpha = .45f), "Percent complete. " + bars.joinToString { "${it.label}: ${if (it.empty) "nothing planned" else "${(it.fraction * 100).roundToInt()} percent"}" }) { go(points[it]) }

        if (scale == CalendarMode.YEAR || scale == CalendarMode.MONTH) {
            val goals = p.bundle.goals.filter { it.year == date.year }
            SectionTitle("Goals in ${date.year}", Modifier.padding(top = 12.dp))
            if (goals.isEmpty()) EmptyText("No goals for this year yet.")
            goals.forEach { g ->
                val t = Progress.goal(g, p.bundle.milestones, p.bundle.tasks)
                Column(Modifier.fillMaxWidth().clickable { actions.open(g) }.heightIn(min = 48.dp).padding(vertical = 8.dp)) {
                    Row(Modifier.padding(bottom = 6.dp)) {
                        Text(g.title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${t.percent}%", style = MaterialTheme.typography.labelLarge)
                    }
                    Bar(t.fraction, itemColor(g.color))
                }
            }
        }
        SectionTitle("History", Modifier.padding(top = 12.dp))
        val history = p.bundle.periods.filter { it.closedAt != null && it.closedTasks + it.closedMilestones > 0 && when (scale) { CalendarMode.YEAR -> Periods.isYear(it.key); CalendarMode.MONTH -> Periods.isMonth(it.key); else -> Periods.isWeek(it.key) } }.sortedByDescending { it.key }
        if (history.isEmpty()) EmptyText("When a ${scale.label.lowercase()} ends, its result is kept here even if you move tasks later.")
        history.take(60).forEach { h ->
            val range = Periods.range(h.key, first)
            Row(Modifier.fillMaxWidth().clickable { go(range.start) }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(when (scale) { CalendarMode.YEAR -> h.key; CalendarMode.MONTH -> range.start.format(Formats.month); else -> Formats.week(range.start) }, style = MaterialTheme.typography.bodyLarge)
                    val now = summary(p, range.start, scale, first)
                    val later = if (!now.empty && (now.fraction * 100).roundToInt() > h.closedPercent) ", now ${(now.fraction * 100).roundToInt()}%" else ""
                    Text("${h.closedTasksDone} of ${h.closedTasks} tasks$later", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${h.closedPercent}%", style = MaterialTheme.typography.titleMedium)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color? = null) = Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.titleSmall, color = color ?: MaterialTheme.colorScheme.onSurface)
}

/** Focus and reflection for a year, month or week. Stored in that period's Markdown file. */
@Composable
fun PeriodNotes(p: PlanState, key: String, prompt: String, vm: PlannerViewModel) {
    val period = p.bundle.periods.find { it.key == key }
    var open by remember(key) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Edit focus and notes") { open = true }.heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(period?.focus?.ifBlank { null } ?: prompt, style = MaterialTheme.typography.bodyLarge, color = if (period?.focus.isNullOrBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            if (!period?.notes.isNullOrBlank()) Text(period!!.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Outlined.Edit, "Edit focus and notes", Modifier.padding(start = 8.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) {
        var focus by remember { mutableStateOf(period?.focus.orEmpty()) }
        var notes by remember { mutableStateOf(period?.notes.orEmpty()) }
        AlertDialog(
            { open = false }, { TextButton({ vm.savePeriod(key, focus, notes); open = false }) { Text("Save") } }, dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
            title = { Text("Focus and notes") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { Field("Focus", focus) { focus = it }; Field("Notes and reflection", notes, minLines = 4) { notes = it } } },
        )
    }
}
