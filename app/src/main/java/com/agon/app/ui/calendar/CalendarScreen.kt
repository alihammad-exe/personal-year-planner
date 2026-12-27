package com.agon.app.ui.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agon.app.domain.Activity
import com.agon.app.domain.ActivityState
import com.agon.app.domain.ItemType
import com.agon.app.domain.Marker
import com.agon.app.domain.Periods
import com.agon.app.domain.Progress
import com.agon.app.ui.CalendarMode
import com.agon.app.ui.Formats
import com.agon.app.ui.PlanState
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.components.Bar
import com.agon.app.ui.components.EmptyText
import com.agon.app.ui.components.ItemActions
import com.agon.app.ui.components.ItemRow
import com.agon.app.ui.components.MarkerIcon
import com.agon.app.ui.components.MonthDialog
import com.agon.app.ui.components.Segments
import com.agon.app.ui.theme.itemColor
import com.agon.app.ui.theme.itemSoft
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private val EPOCH = LocalDate.of(1900, 1, 1)

/** Maps pager pages to dates for one calendar view. */
private class Paging(val mode: CalendarMode, val first: DayOfWeek) {
    private val origin = Periods.weekStart(EPOCH, first)
    val count = when (mode) { CalendarMode.YEAR -> 1100; CalendarMode.MONTH -> 13200; CalendarMode.WEEK -> 57390; CalendarMode.DAY -> 401760 }
    fun page(d: LocalDate): Int = when (mode) {
        CalendarMode.YEAR -> d.year - 1900
        CalendarMode.MONTH -> (d.year - 1900) * 12 + d.monthValue - 1
        CalendarMode.WEEK -> (ChronoUnit.DAYS.between(origin, d) / 7).toInt()
        CalendarMode.DAY -> ChronoUnit.DAYS.between(EPOCH, d).toInt()
    }.coerceIn(0, count - 1)

    /** First date of a page. */
    fun start(page: Int): LocalDate = when (mode) {
        CalendarMode.YEAR -> LocalDate.of(1900 + page, 1, 1)
        CalendarMode.MONTH -> EPOCH.plusMonths(page.toLong())
        CalendarMode.WEEK -> origin.plusWeeks(page.toLong())
        CalendarMode.DAY -> EPOCH.plusDays(page.toLong())
    }

    /** Date to select after turning to a page: today when visible, otherwise a stable position. */
    fun land(page: Int, from: LocalDate, today: LocalDate): LocalDate = when {
        page(today) == page -> today
        mode == CalendarMode.WEEK -> start(page).plusDays(ChronoUnit.DAYS.between(Periods.weekStart(from, first), from))
        mode == CalendarMode.YEAR -> from.withYear(1900 + page)
        else -> start(page)
    }
}

@Composable
fun CalendarScreen(vm: PlannerViewModel, actions: ItemActions, onWorkspaces: () -> Unit, onAdd: (ItemType, LocalDate) -> Unit) {
    val state by vm.calendar.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val paging = remember(state.mode, prefs.firstDay) { Paging(state.mode, prefs.firstDay) }
    var jump by remember { mutableStateOf(false) }
    var legend by remember { mutableStateOf(false) }

    // Back returns to the current month before it leaves the app.
    BackHandler(state.mode != CalendarMode.MONTH || YearMonth.from(state.date) != YearMonth.from(today)) { vm.resetCalendar() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClick = onWorkspaces).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    plan?.let {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(itemColor(it.ws.color)))
                        Text(it.ws.name, Modifier.padding(start = 8.dp).weight(1f, false), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Default.ArrowDropDown, "Switch workspace", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TextButton({ vm.showDate(today) }, enabled = paging.page(state.date) != paging.page(today) || state.date != today) { Text("Today") }
                IconButton({ legend = true }) { Icon(Icons.AutoMirrored.Outlined.HelpOutline, "What the markers mean", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (state.mode) {
                        CalendarMode.YEAR -> "${state.date.year}"
                        CalendarMode.MONTH -> state.date.format(Formats.month)
                        CalendarMode.WEEK -> Formats.week(Periods.weekStart(state.date, prefs.firstDay))
                        CalendarMode.DAY -> state.date.format(Formats.long)
                    },
                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Choose month and year") { jump = true }.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.headlineMedium, maxLines = 1, autoSize = TextAutoSize.StepBased(14.sp, MaterialTheme.typography.headlineMedium.fontSize),
                )
                val page = paging.page(state.date)
                IconButton({ vm.showDate(paging.land(page - 1, state.date, today)) }, enabled = page > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous ${state.mode.label.lowercase()}") }
                IconButton({ vm.showDate(paging.land(page + 1, state.date, today)) }, enabled = page < paging.count - 1) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next ${state.mode.label.lowercase()}") }
            }
            Segments(CalendarMode.entries, state.mode, { it.label }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { vm.showDate(state.date, it) }

            androidx.compose.runtime.key(state.mode, prefs.firstDay) {
                CalendarPager(paging, state.date, today, { vm.showDate(it) }) { page ->
                    val start = paging.start(page)
                    val p = plan
                    when (state.mode) {
                        CalendarMode.MONTH -> MonthPage(YearMonth.from(start), state.date, today, prefs.firstDay, p, actions, { vm.showDate(it) }, { onAdd(ItemType.TASK, it) })
                        CalendarMode.YEAR -> YearPage(start.year, today, prefs.firstDay, p) { vm.showDate(if (YearMonth.from(today) == it) today else it.atDay(1), CalendarMode.MONTH) }
                        CalendarMode.WEEK -> WeekPage(start, today, p, actions, { vm.showDate(it, CalendarMode.DAY) }, { onAdd(ItemType.TASK, it) })
                        CalendarMode.DAY -> DayPage(start, today, p, actions)
                    }
                }
            }
        }
        AddButton(Modifier.align(Alignment.BottomEnd).padding(16.dp)) { onAdd(it, state.date) }
    }
    if (jump) MonthDialog(YearMonth.from(state.date), { jump = false }) { ym ->
        vm.showDate(if (YearMonth.from(today) == ym) today else ym.atDay(1))
    }
    if (legend) Legend { legend = false }
}

@Composable
fun AddButton(modifier: Modifier = Modifier, onAdd: (ItemType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        FloatingActionButton({ open = true }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Default.Add, "Add") }
        DropdownMenu(open, { open = false }) {
            ItemType.entries.reversed().forEach { t -> DropdownMenuItem({ Text("New ${t.label.lowercase()}") }, { open = false; onAdd(t) }) }
        }
    }
}

@Composable
private fun CalendarPager(paging: Paging, date: LocalDate, today: LocalDate, onDate: (LocalDate) -> Unit, content: @Composable (Int) -> Unit) {
    val pager = rememberPagerState(paging.page(date)) { paging.count }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    var byHand by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(date)
    val now by rememberUpdatedState(today)
    LaunchedEffect(dragged) { if (dragged) byHand = true }
    LaunchedEffect(date) {
        val target = paging.page(date)
        if (pager.currentPage != target || pager.targetPage != target) {
            byHand = false
            if (kotlin.math.abs(pager.currentPage - target) <= 1) pager.animateScrollToPage(target) else pager.scrollToPage(target)
        }
    }
    // Only pages turned by hand change the date; programmatic scrolling already follows it.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { if (byHand && it != paging.page(current)) onDate(paging.land(it, current, now)); byHand = false }
    }
    HorizontalPager(pager, Modifier.fillMaxSize(), key = { it }) { page -> content(page) }
}

// ---------- month ----------

@Composable
private fun MonthPage(
    month: YearMonth, selected: LocalDate, today: LocalDate, first: DayOfWeek, plan: PlanState?, actions: ItemActions, onSelect: (LocalDate) -> Unit, onAdd: (LocalDate) -> Unit,
) {
    val shown = if (YearMonth.from(selected) == month) selected else if (YearMonth.from(today) == month) today else month.atDay(1)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 640.dp
        if (wide) Row(Modifier.fillMaxSize()) {
            MonthGrid(month, shown, today, first, plan, this@BoxWithConstraints.maxHeight >= 480.dp, Modifier.weight(1.5f).fillMaxHeight().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), onSelect)
            Agenda(shown, today, plan, actions, onAdd, Modifier.weight(1f).fillMaxHeight())
        } else if (maxHeight < 440.dp) {
            // Short screens: the grid scrolls away with the list instead of squeezing it out.
            Agenda(shown, today, plan, actions, onAdd, Modifier.fillMaxSize()) { MonthGrid(month, shown, today, first, plan, false, Modifier.fillMaxWidth().height(300.dp), onSelect) }
        } else {
            val gridHeight = (maxHeight * 0.58f).coerceIn(270.dp, 430.dp)
            Column(Modifier.fillMaxSize()) {
                MonthGrid(month, shown, today, first, plan, false, Modifier.fillMaxWidth().height(gridHeight).padding(horizontal = 8.dp), onSelect)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Agenda(shown, today, plan, actions, onAdd, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, selected: LocalDate, today: LocalDate, first: DayOfWeek, plan: PlanState?, titles: Boolean, modifier: Modifier, onSelect: (LocalDate) -> Unit) {
    val start = Periods.weekStart(month.atDay(1), first)
    val weeks = ((ChronoUnit.DAYS.between(start, month.atEndOfMonth()) / 7) + 1).toInt()
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            (0L..6L).forEach { i ->
                val d = start.plusDays(i).dayOfWeek
                Text(
                    d.getDisplayName(TextStyle.SHORT, Locale.getDefault()), Modifier.weight(1f).semantics { contentDescription = d.getDisplayName(TextStyle.FULL, Locale.getDefault()) },
                    style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        repeat(weeks) { w ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                (0L..6L).forEach { i ->
                    val d = start.plusDays(w * 7 + i)
                    DayCell(d, YearMonth.from(d) == month, d == selected, d == today, plan?.activities?.get(d).orEmpty(), titles, Modifier.weight(1f).fillMaxHeight()) { onSelect(d) }
                }
            }
        }
    }
}

private fun describe(d: LocalDate, list: List<Activity>, today: Boolean) = buildString {
    append(d.format(Formats.full)); append(" ").append(d.year)
    if (today) append(", today")
    if (list.isEmpty()) append(", nothing planned") else {
        append(", ${list.size} ${if (list.size == 1) "activity" else "activities"}")
        list.count { it.state == ActivityState.DONE }.let { if (it > 0) append(", $it completed") }
        list.count { it.state == ActivityState.OVERDUE }.let { if (it > 0) append(", $it overdue") }
    }
}

@Composable
private fun DayCell(d: LocalDate, inMonth: Boolean, selected: Boolean, today: Boolean, list: List<Activity>, titles: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val alpha = if (inMonth) 1f else .38f
    Column(
        modifier.padding(1.5.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) cs.primaryContainer else Color.Transparent)
            .selectable(selected, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = describe(d, list, today) }
            .padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(if (today) cs.primary else Color.Transparent), contentAlignment = Alignment.Center) {
            Text(
                "${d.dayOfMonth}", maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, style = MaterialTheme.typography.bodyMedium, fontWeight = if (today || selected) FontWeight.Bold else FontWeight.Medium,
                color = when { today -> cs.onPrimary; selected -> cs.onPrimaryContainer; else -> cs.onSurface.copy(alpha = alpha) },
            )
        }
        if (titles) {
            list.take(2).forEach { a ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp).clip(RoundedCornerShape(4.dp)).background(itemSoft(a.color)).padding(horizontal = 4.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    MarkerIcon(a.marker, a.state, itemColor(a.color))
                    Text(a.item.title, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (list.size > 2) Text("+${list.size - 2}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        } else if (list.isNotEmpty()) {
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                val show = if (list.size > 4) 3 else list.size
                list.sortedBy { it.state == ActivityState.DONE }.take(show).forEach { MarkerIcon(it.marker, it.state, itemColor(it.color).copy(alpha = alpha)) }
                if (list.size > show) Text("+${list.size - show}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Agenda(date: LocalDate, today: LocalDate, plan: PlanState?, actions: ItemActions, onAdd: (LocalDate) -> Unit, modifier: Modifier, header: (@Composable () -> Unit)? = null) {
    val list = plan?.activities?.get(date).orEmpty()
    LazyColumn(modifier, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 88.dp)) {
        header?.let { item { it() } }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (date == today) "Today, ${date.format(Formats.dayMonth)}" else date.format(Formats.full), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (list.isNotEmpty()) Text("${list.count { it.state == ActivityState.DONE }} of ${list.size} done", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                IconButton({ onAdd(date) }) { Icon(Icons.Default.Add, "Add a task on this day", tint = MaterialTheme.colorScheme.primary) }
            }
        }
        if (plan == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(8.dp)) }
        else if (list.isEmpty()) item { EmptyText("Nothing planned for this day.", Modifier.padding(horizontal = 8.dp)) }
        else items(list, key = { it.key }) { a -> ItemRow(a.item, plan, actions, Modifier.animateItem(), meta = a.label.takeIf { a.marker != Marker.TASK }, showDate = false) }
    }
}

// ---------- year ----------

@Composable
private fun YearPage(year: Int, today: LocalDate, first: DayOfWeek, plan: PlanState?, onMonth: (YearMonth) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(12) { i -> YearMonth.of(year, i + 1).let { MiniMonth(it, today, first, plan) { onMonth(it) } } }
    }
}

@Composable
private fun MiniMonth(month: YearMonth, today: LocalDate, first: DayOfWeek, plan: PlanState?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(64)
    val style = MaterialTheme.typography.labelSmall
    val days = remember(plan, month) { (1..month.lengthOfMonth()).map { plan?.activities?.get(month.atDay(it)).orEmpty() } }
    val total = days.sumOf { it.size }
    val open = days.sumOf { l -> l.count { it.state != ActivityState.DONE } }
    val late = days.sumOf { l -> l.count { it.state == ActivityState.OVERDUE } }
    val name = month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    val tint = itemSoft(plan?.ws?.color ?: "#5B6FB5")
    val strong = itemColor(plan?.ws?.color ?: "#5B6FB5")
    val summary = if (total == 0) "Free" else if (late > 0) "$late overdue" else if (open == 0) "All done" else "$open open"
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(8.dp)
            .clearAndSetSemantics { contentDescription = "$name ${month.year}, $total activities, $open open, $late overdue" },
    ) {
        Text(name, style = MaterialTheme.typography.titleSmall, color = if (YearMonth.from(today) == month) cs.primary else cs.onSurface, maxLines = 1)
        val offset = ChronoUnit.DAYS.between(Periods.weekStart(month.atDay(1), first), month.atDay(1)).toInt()
        Canvas(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(92.dp)) {
            val w = size.width / 7
            val h = size.height / 6
            for (d in 1..month.lengthOfMonth()) {
                val idx = offset + d - 1
                val c = Offset(w * (idx % 7) + w / 2, h * (idx / 7) + h / 2)
                val list = days[d - 1]
                val r = minOf(w, h) / 2
                val isToday = month.atDay(d) == today
                val overdue = list.any { it.state == ActivityState.OVERDUE }
                if (list.isNotEmpty()) drawCircle(if (overdue) cs.errorContainer else tint, r, c)
                if (list.any { it.state != ActivityState.DONE && it.marker != Marker.TASK }) drawCircle(if (overdue) cs.error else strong, r - .5.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                if (isToday) drawCircle(cs.primary, r, c)
                val t = measurer.measure("$d", style.copy(fontSize = style.fontSize * .78f, color = if (isToday) cs.onPrimary else if (list.isEmpty()) cs.onSurfaceVariant else cs.onSurface))
                drawText(t, topLeft = Offset(c.x - t.size.width / 2, c.y - t.size.height / 2))
            }
        }
        Text(summary, style = style, color = if (late > 0) cs.error else cs.onSurfaceVariant)
    }
}

// ---------- week ----------

@Composable
private fun WeekPage(start: LocalDate, today: LocalDate, plan: PlanState?, actions: ItemActions, onDay: (LocalDate) -> Unit, onAdd: (LocalDate) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        val stats = plan?.let { Progress.week(it.bundle, start, today) }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Text(if (stats == null || stats.tasks.total == 0) "No tasks this week" else "${stats.tasks.done} of ${stats.tasks.total} tasks done", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (stats != null && stats.overdue > 0) Text("${stats.overdue} overdue", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            Bar(stats?.fraction ?: 0f, MaterialTheme.colorScheme.tertiary)
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 1300.dp) Row(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                (0L..6L).forEach { i ->
                    val d = start.plusDays(i)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(4.dp)) { DayLabel(d, today) { onDay(d) }; DayItems(d, plan, actions, onAdd) }
                }
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(7) { i ->
                    val d = start.plusDays(i.toLong())
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                        DayLabel(d, today) { onDay(d) }
                        Column(Modifier.weight(1f)) { DayItems(d, plan, actions, onAdd) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayLabel(d: LocalDate, today: LocalDate, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(56.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Open day", onClick = onClick).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        Box(Modifier.size(34.dp).clip(CircleShape).background(if (d == today) cs.primary else Color.Transparent), contentAlignment = Alignment.Center) {
            Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleLarge, color = if (d == today) cs.onPrimary else cs.onSurface)
        }
    }
}

@Composable
private fun DayItems(d: LocalDate, plan: PlanState?, actions: ItemActions, onAdd: (LocalDate) -> Unit) {
    val list = plan?.activities?.get(d).orEmpty()
    if (list.isEmpty()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onAdd(d) }.heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Add, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
        Text("Add a task", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else list.forEach { a -> androidx.compose.runtime.key(a.key) { ItemRow(a.item, plan!!, actions, meta = a.label.takeIf { a.marker != Marker.TASK }, showDate = false) } }
}

// ---------- day ----------

@Composable
private fun DayPage(d: LocalDate, today: LocalDate, plan: PlanState?, actions: ItemActions) {
    val list = plan?.activities?.get(d).orEmpty()
    val anyTime = list.filter { it.time == null }
    val timed = list.filter { it.time != null }
    val earlier = if (d == today && plan != null) plan.bundle.tasks.filter { t -> t.isOverdue(today) && t.day != today }.sortedBy { it.day } else emptyList()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 88.dp)) {
        if (list.isEmpty() && earlier.isEmpty()) item { EmptyText(if (plan == null) "Loading\u2026" else "Nothing planned for this day.", Modifier.padding(horizontal = 8.dp)) }
        if (anyTime.isNotEmpty()) {
            item { Header("Any time") }
            items(anyTime, key = { it.key }) { ItemRow(it.item, plan!!, actions, Modifier.animateItem(), meta = it.label.takeIf { _ -> it.marker != Marker.TASK }, showDate = false) }
        }
        if (timed.isNotEmpty()) {
            item { Header("Schedule") }
            items(timed, key = { it.key }) { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.time!!.format(Formats.time), Modifier.widthIn(min = 64.dp).padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, color = itemColor(a.color))
                    ItemRow(a.item, plan!!, actions, Modifier.weight(1f), showDate = false)
                }
            }
        }
        if (earlier.isNotEmpty()) {
            item { Header("Still open from earlier") }
            items(earlier, key = { "late-" + it.id }) { ItemRow(it, plan!!, actions) }
        }
    }
}

@Composable
private fun Header(text: String) = Text(text, Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Legend(onClose: () -> Unit) = AlertDialog(
    onClose, { TextButton(onClose) { Text("Close") } }, title = { Text("Calendar markers") },
    text = {
        val c = itemColor("#5B6FB5")
        Column(Modifier.verticalScroll(rememberScrollState())) {
            listOf(
                Triple(Marker.TASK, ActivityState.UPCOMING, "Task to do"), Triple(Marker.MILESTONE, ActivityState.UPCOMING, "Milestone"),
                Triple(Marker.DEADLINE, ActivityState.UPCOMING, "Deadline"), Triple(Marker.TASK, ActivityState.OVERDUE, "Overdue: red outline, same shapes"),
                Triple(Marker.TASK, ActivityState.DONE, "Completed"),
            ).forEach { (m, s, t) ->
                Row(Modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) { MarkerIcon(m, s, c, 14.dp); Spacer(Modifier.width(14.dp)); Text(t) }
            }
            Text("Upcoming items use the colour of their goal or milestone.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
        }
    },
)
