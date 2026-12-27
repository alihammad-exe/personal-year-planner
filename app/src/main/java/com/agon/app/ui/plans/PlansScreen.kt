package com.agon.app.ui.plans

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agon.app.data.Prefs
import com.agon.app.domain.Goal
import com.agon.app.domain.ItemType
import com.agon.app.domain.Periods
import com.agon.app.domain.Progress
import com.agon.app.domain.Task
import com.agon.app.ui.Formats
import com.agon.app.ui.PlanState
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.calendar.AddButton
import com.agon.app.ui.components.Bar
import com.agon.app.ui.components.EmptyText
import com.agon.app.ui.components.ItemActions
import com.agon.app.ui.components.ItemMenu
import com.agon.app.ui.components.ItemRow
import com.agon.app.ui.components.RoundCheck
import com.agon.app.ui.components.SectionTitle
import com.agon.app.ui.components.Segments
import com.agon.app.ui.components.YearStepper
import com.agon.app.ui.edit.Preset
import com.agon.app.ui.progress.PeriodNotes
import com.agon.app.ui.theme.itemColor
import com.agon.app.ui.theme.itemSoft
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private val Tabs = listOf("Goals", "Milestones", "Tasks")

@Composable
fun PlansScreen(vm: PlannerViewModel, actions: ItemActions, onWorkspaces: () -> Unit, onAdd: (ItemType, Preset) -> Unit) {
    val plan by vm.plan.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val p = plan
    if (p == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    var tab by rememberSaveable { mutableStateOf(Tabs[0]) }
    var year by rememberSaveable(p.ws.id) { mutableIntStateOf(defaultYear(p)) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Workspaces", onClick = onWorkspaces).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(itemColor(p.ws.color)))
                    Text(p.ws.name, Modifier.padding(start = 10.dp).weight(1f, false), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                if (tab != "Tasks") YearStepper(year) { year = it }
            }
            Segments(Tabs, tab, { it }, Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { tab = it }
            when (tab) {
                "Goals" -> GoalsTab(p, year, vm, actions, { onAdd(ItemType.GOAL, Preset(year = year)) }) { tab = "Milestones" }
                "Milestones" -> MilestonesTab(p, year, actions) { onAdd(ItemType.MILESTONE, Preset(date = if (it == YearMonth.from(p.today)) null else it.atEndOfMonth(), year = year)) }
                else -> TasksTab(p, prefs, actions)
            }
        }
        AddButton(Modifier.align(Alignment.BottomEnd).padding(16.dp)) { onAdd(it, Preset(year = year)) }
    }
}

/** The year with goals closest to now, so a planner for next year opens there. */
fun defaultYear(p: PlanState): Int {
    val years = (p.bundle.goals.map { it.year } + p.bundle.milestones.map { it.month.year }).toSet()
    return if (p.today.year in years || years.isEmpty()) Regex("\\b(20\\d\\d)\\b").find(p.ws.name)?.value?.toInt()?.takeIf { years.isEmpty() } ?: p.today.year
    else years.filter { it > p.today.year }.minOrNull() ?: years.max()
}

@Composable
private fun GoalsTab(p: PlanState, year: Int, vm: PlannerViewModel, actions: ItemActions, onAdd: () -> Unit, onMonths: () -> Unit) {
    val goals = p.bundle.goals.filter { it.year == year }
    val stats = Progress.year(p.bundle, year)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp)) {
        item {
            Column(Modifier.padding(vertical = 8.dp)) {
                Row(Modifier.padding(bottom = 6.dp)) {
                    Text("${stats.goals.done} of ${stats.goals.total} goals completed", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("${stats.percent}%", style = MaterialTheme.typography.titleSmall)
                }
                Bar(stats.fraction, itemColor(p.ws.color), height = 8.dp)
            }
            PeriodNotes(p, "$year", "What is this year about?", vm)
            SectionTitle("Twelve months")
            YearStrip(p, year, onMonths)
            SectionTitle("Goals and projects", Modifier.padding(top = 12.dp)) { TextButton(onAdd) { Text("Add goal") } }
        }
        if (goals.isEmpty()) item { EmptyText("No goals for $year yet. Add one, then break it into monthly milestones.") }
        items(goals.sortedWith(compareBy<Goal> { it.isDone }.thenByDescending { it.priority }), key = { it.id }) { g -> GoalRow(g, p, actions, Modifier.animateItem()) }
    }
}

@Composable
private fun YearStrip(p: PlanState, year: Int, onClick: () -> Unit) {
    val byMonth = p.bundle.milestones.filter { it.month.year == year }.groupBy { it.month.monthValue }
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Show milestones", onClick = onClick), Arrangement.spacedBy(6.dp)) {
        (1..12).chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                row.forEach { m ->
                    val ms = byMonth[m].orEmpty()
                    val now = p.today.year == year && p.today.monthValue == m
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (ms.isEmpty()) MaterialTheme.colorScheme.surfaceVariant else itemSoft(p.colorOf(ms.first()))).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(java.time.Month.of(m).getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = if (now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text(if (ms.isEmpty()) "\u2013" else "${ms.count { it.isDone }}/${ms.size}", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

@Composable
fun GoalRow(g: Goal, p: PlanState, actions: ItemActions, modifier: Modifier = Modifier) {
    val tally = Progress.goal(g, p.bundle.milestones, p.bundle.tasks)
    val children = Progress.hasChildren(g, p.bundle)
    val color = itemColor(g.color)
    val due = g.deadline ?: g.endDate
    Row(modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp)).background(itemSoft(g.color)).clickable { actions.open(g) }.padding(start = if (children) 16.dp else 4.dp, top = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!children) RoundCheck(g.isDone, color, if (g.isDone) "Reopen ${g.title}" else "Complete ${g.title}") { actions.vm.setDone(g, it) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ItemMenu(g, actions)
            }
            Text(
                listOfNotNull(if (g.project) "Project" else null, g.category.ifBlank { null }, g.status.label, due?.let { "Due ${Formats.relative(it, p.today)}" }).joinToString(" \u00B7 "),
                Modifier.padding(end = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall,
                color = if (!g.isDone && due != null && due < p.today) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Bar(tally.fraction, color, Modifier.weight(1f))
                Text("${tally.percent}%", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun MilestonesTab(p: PlanState, year: Int, actions: ItemActions, onAdd: (YearMonth) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp)) {
        (1..12).map { YearMonth.of(year, it) }.forEach { ym ->
            val ms = p.bundle.milestones.filter { it.month == ym }
            item(key = ym.toString()) {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault()), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            color = if (ym == YearMonth.from(p.today)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        if (ms.isNotEmpty()) Text("${ms.count { it.isDone }} of ${ms.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton({ onAdd(ym) }) { Icon(Icons.Default.Add, "Add a milestone in ${ym.format(Formats.month)}", tint = MaterialTheme.colorScheme.primary) }
                    }
                    if (ms.isEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            items(ms, key = { it.id }) { ItemRow(it, p, actions, Modifier.animateItem()) }
        }
    }
}

private enum class Filter(val label: String) { OPEN("Open"), WEEK("This week"), OVERDUE("Overdue"), UPCOMING("Upcoming"), UNDATED("No date"), DONE("Done") }

@Composable
private fun TasksTab(p: PlanState, prefs: Prefs, actions: ItemActions) {
    var filter by rememberSaveable { mutableStateOf(Filter.OPEN) }
    var query by rememberSaveable { mutableStateOf("") }
    val week = remember(p.today, prefs.firstDay) { Periods.weekStart(p.today, prefs.firstDay).let { it..it.plusDays(6) } }
    fun matches(t: Task, f: Filter) = when (f) {
        Filter.OPEN -> !t.done
        Filter.WEEK -> t.day?.let { it in week } == true
        Filter.OVERDUE -> t.isOverdue(p.today)
        Filter.UPCOMING -> !t.done && t.day?.let { it > p.today } == true
        Filter.UNDATED -> !t.done && t.day == null
        Filter.DONE -> t.done
    }
    val shown = remember(p, filter, query, week) {
        p.bundle.tasks.filter { matches(it, filter) && (query.isBlank() || listOf(it.title, it.description, it.notes).any { s -> s.contains(query.trim(), true) }) }
            .let { l -> if (filter == Filter.DONE) l.sortedByDescending { it.completedAt } else l.sortedWith(compareBy(nullsLast()) { it.day }) }
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), placeholder = { Text("Search tasks") }, singleLine = true, shape = MaterialTheme.shapes.medium,
            leadingIcon = { Icon(Icons.Outlined.Search, null) }, trailingIcon = if (query.isEmpty()) null else ({ IconButton({ query = "" }) { Icon(Icons.Default.Close, "Clear search") } }),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            Filter.entries.forEach { f -> FilterChip(filter == f, { filter = f }, { Text("${f.label} ${p.bundle.tasks.count { matches(it, f) }}") }) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 88.dp)) {
            if (shown.isEmpty()) item {
                EmptyText(
                    when {
                        query.isNotBlank() -> "No tasks match \u201C${query.trim()}\u201D."
                        filter == Filter.OVERDUE -> "Nothing is overdue."
                        filter == Filter.DONE -> "Completed tasks will be listed here."
                        else -> "No tasks here yet. Use + to add one."
                    }, Modifier.padding(horizontal = 8.dp),
                )
            }
            items(shown, key = { it.id }) { ItemRow(it, p, actions, Modifier.animateItem()) }
        }
    }
}
