package com.agon.app.ui.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.agon.app.domain.Goal
import com.agon.app.domain.ItemType
import com.agon.app.domain.Milestone
import com.agon.app.domain.PlanItem
import com.agon.app.domain.Priority
import com.agon.app.domain.Progress
import com.agon.app.domain.Status
import com.agon.app.domain.Task
import com.agon.app.ui.Formats
import com.agon.app.ui.PlanState
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.components.BackBar
import com.agon.app.ui.components.ColorPicker
import com.agon.app.ui.components.DateDialog
import com.agon.app.ui.components.MonthDialog
import com.agon.app.ui.components.TimeDialog
import com.agon.app.ui.components.YearStepper
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** Survives rotation because it lives with the navigation entry. */
class EditorHolder : ViewModel() {
    var original by mutableStateOf<PlanItem?>(null)
    var draft by mutableStateOf<PlanItem?>(null)
    var isNew = false
}

/** What a new item starts with. */
data class Preset(val date: LocalDate? = null, val goalId: String? = null, val milestoneId: String? = null, val year: Int? = null)

private fun create(type: ItemType, p: Preset, plan: PlanState): PlanItem {
    val ws = plan.ws.id
    val day = p.date ?: plan.today
    return when (type) {
        ItemType.GOAL -> Goal(workspaceId = ws, title = "", year = p.year ?: day.year, color = plan.ws.color)
        ItemType.MILESTONE -> {
            val goal = plan.goals[p.goalId]
            val month = if (p.date == null && goal != null && goal.year != day.year) YearMonth.of(goal.year, 1) else if (p.date == null && p.year != null && p.year != day.year) YearMonth.of(p.year, 1) else YearMonth.from(day)
            Milestone(workspaceId = ws, title = "", goalId = p.goalId, month = month, deadline = p.date ?: month.atEndOfMonth())
        }
        ItemType.TASK -> Task(workspaceId = ws, title = "", goalId = plan.milestones[p.milestoneId]?.goalId ?: p.goalId, milestoneId = p.milestoneId, date = p.date ?: plan.today)
    }
}

@Composable
fun EditorScreen(vm: PlannerViewModel, type: ItemType, id: String?, preset: Preset, onClose: () -> Unit) {
    val plan by vm.plan.collectAsStateWithLifecycle()
    val holder = viewModel<EditorHolder>()
    LaunchedEffect(plan == null) {
        val p = plan
        if (holder.draft == null && p != null) {
            val item = id?.let(p::find)
            holder.isNew = item == null
            holder.original = item ?: create(type, preset, p)
            holder.draft = holder.original
        }
    }
    val draft = holder.draft
    val state = plan
    if (draft == null || state == null) return
    var confirm by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    val leave = { if (draft != holder.original) confirm = true else onClose() }
    BackHandler(onBack = leave)
    val dateError = dateError(draft)
    fun set(item: PlanItem) { holder.draft = item }
    fun save() {
        tried = true
        if (draft.title.isNotBlank() && dateError == null) { vm.save(draft); onClose() }
    }

    Column(Modifier.fillMaxSize().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        BackBar(if (holder.isNew) "New ${type.label.lowercase()}" else "Edit ${type.label.lowercase()}", leave) {
            Button(::save, Modifier.padding(end = 12.dp)) { Text("Save") }
        }
        Column(Modifier.widthIn(max = 640.dp).weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (holder.isNew && draft.title.isEmpty()) runCatching { focus.requestFocus() } }
            Field("Title", draft.title, Modifier.focusRequester(focus), single = true, error = if (tried && draft.title.isBlank()) "Add a title to save" else null) { set(draft.edit(title = it)) }
            Field("Description", draft.description) { set(draft.edit(description = it)) }
            when (draft) {
                is Goal -> GoalFields(draft, state, ::set)
                is Milestone -> MilestoneFields(draft, state, ::set)
                is Task -> TaskFields(draft, state, ::set)
            }
            dateError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Field("Notes", draft.notes, minLines = 3) { set(draft.edit(notes = it)) }
        }
    }
    if (confirm) AlertDialog(
        { confirm = false }, { TextButton({ confirm = false; onClose() }) { Text("Discard changes") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep editing") } }, title = { Text("Discard your changes?") }, text = { Text("What you typed here has not been saved.") },
    )
}

private fun PlanItem.edit(title: String = this.title, description: String = this.description, notes: String = this.notes): PlanItem = when (this) {
    is Goal -> copy(title = title, description = description, notes = notes)
    is Milestone -> copy(title = title, description = description, notes = notes)
    is Task -> copy(title = title, description = description, notes = notes)
}

private fun dateError(i: PlanItem): String? {
    fun range(s: LocalDate?, e: LocalDate?, d: LocalDate?) = when {
        s != null && e != null && e < s -> "The end date is before the start date."
        s != null && d != null && d < s -> "The deadline is before the start date."
        else -> null
    }
    return when (i) {
        is Goal -> range(i.startDate, i.endDate, i.deadline)
        is Milestone -> range(i.startDate, i.endDate, i.deadline)
        is Task -> if (i.date != null && i.deadline != null && i.deadline < i.date) "The deadline is before the scheduled date." else null
    }
}

@Composable
private fun GoalFields(g: Goal, plan: PlanState, set: (PlanItem) -> Unit) {
    Chips("Type", listOf(false, true), g.project, { if (it) "Project" else "Goal" }) { set(g.copy(project = it)) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text("Year", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); YearStepper(g.year) { set(g.copy(year = it)) } }
    val used = plan.bundle.goals.map { it.category }.filter { it.isNotBlank() }
    Field("Category", g.category, single = true) { set(g.copy(category = it)) }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        (used + listOf("Health", "Career", "Learning", "Finance", "Home", "Relationships")).distinct().take(10).forEach { c -> FilterChip(g.category == c, { set(g.copy(category = c)) }, { Text(c) }) }
    }
    DateField("Start date", g.startDate, LocalDate.of(g.year, 1, 1)) { set(g.copy(startDate = it)) }
    DateField("End date", g.endDate, LocalDate.of(g.year, 12, 31)) { set(g.copy(endDate = it)) }
    DateField("Deadline", g.deadline, LocalDate.of(g.year, 12, 31)) { set(g.copy(deadline = it)) }
    PriorityChips(g.priority) { set(g.copy(priority = it)) }
    StatusChips(g.status, Progress.hasChildren(g, plan.bundle), "milestones and tasks") { set(g.copy(status = it)) }
    Label("Colour")
    ColorPicker(g.color) { set(g.copy(color = it)) }
}

@Composable
private fun MilestoneFields(m: Milestone, plan: PlanState, set: (PlanItem) -> Unit) {
    Picker("Goal", plan.bundle.goals, plan.goals[m.goalId], { it.title }, "No goal") { set(m.copy(goalId = it?.id)) }
    var months by remember { mutableStateOf(false) }
    PickRow("Month", m.month.format(Formats.month), { Icon(Icons.Outlined.CalendarToday, null) }, null) { months = true }
    if (months) MonthDialog(m.month, { months = false }) { ym ->
        // A deadline at the old month's end follows the month.
        set(m.copy(month = ym, deadline = if (m.deadline == m.month.atEndOfMonth()) ym.atEndOfMonth() else m.deadline))
    }
    DateField("Start date", m.startDate, m.month.atDay(1)) { set(m.copy(startDate = it)) }
    DateField("End date", m.endDate, m.month.atEndOfMonth()) { set(m.copy(endDate = it)) }
    DateField("Deadline", m.deadline, m.month.atEndOfMonth()) { set(m.copy(deadline = it)) }
    PriorityChips(m.priority) { set(m.copy(priority = it)) }
    StatusChips(m.status, Progress.hasChildren(m, plan.bundle), "tasks") { set(m.copy(status = it)) }
    Label("Colour")
    Row { FilterChip(m.color.isBlank(), { set(m.copy(color = if (m.color.isBlank()) plan.colorOf(m) else "")) }, { Text("Same as goal") }) }
    if (m.color.isNotBlank()) ColorPicker(m.color) { set(m.copy(color = it)) }
}

@Composable
private fun TaskFields(t: Task, plan: PlanState, set: (PlanItem) -> Unit) {
    DateField("Scheduled date", t.date, plan.today) { set(t.copy(date = it, time = if (it == null) null else t.time)) }
    var clock by remember { mutableStateOf(false) }
    if (t.date != null) PickRow("Time", t.time?.format(Formats.time), { Icon(Icons.Outlined.Schedule, null) }, { set(t.copy(time = null)) }) { clock = true }
    if (clock) TimeDialog(t.time ?: LocalTime.of(9, 0), { clock = false }) { set(t.copy(time = it)) }
    DateField("Deadline", t.deadline, t.date ?: plan.today) { set(t.copy(deadline = it)) }
    PriorityChips(t.priority) { set(t.copy(priority = it)) }
    Picker("Goal", plan.bundle.goals, plan.goals[t.goalId], { it.title }, "No goal") { g ->
        set(t.copy(goalId = g?.id, milestoneId = t.milestoneId?.takeIf { plan.milestones[it]?.goalId == g?.id }))
    }
    val ms = plan.bundle.milestones.filter { t.goalId == null || it.goalId == t.goalId }
    Picker("Milestone", ms, plan.milestones[t.milestoneId], { "${it.title} (${it.month.format(Formats.month)})" }, "No milestone") { m ->
        set(t.copy(milestoneId = m?.id, goalId = if (m != null) m.goalId else t.goalId))
    }
    Row(Modifier.fillMaxWidth()) { FilterChip(t.done, { set(t.copy(done = !t.done)) }, { Text(if (t.done) "Completed" else "Mark as completed") }) }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Field(label: String, value: String, modifier: Modifier = Modifier, single: Boolean = false, minLines: Int = 1, error: String? = null, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = single, minLines = minLines, isError = error != null,
    supportingText = error?.let { { Text(it) } }, shape = MaterialTheme.shapes.medium,
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = if (single) ImeAction.Next else ImeAction.Default),
)

@Composable
private fun <T> Chips(label: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit) = Column {
    Label(label)
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(name(it)) }) } }
}

@Composable
private fun PriorityChips(p: Priority, onSelect: (Priority) -> Unit) = Chips("Priority", Priority.entries, p, { it.label }, onSelect)

@Composable
private fun StatusChips(s: Status, calculated: Boolean, children: String, onSelect: (Status) -> Unit) = Column {
    Chips("Status", if (calculated) Status.entries - Status.COMPLETED else Status.entries, s, { it.label }, onSelect)
    if (calculated) Text(if (s == Status.COMPLETED) "Completed, because all of its $children are done." else "It completes by itself when all of its $children are done.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun DateField(label: String, value: LocalDate?, start: LocalDate, onChange: (LocalDate?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    PickRow(label, value?.format(Formats.long), { Icon(Icons.Outlined.CalendarToday, null) }, { onChange(null) }) { open = true }
    if (open) DateDialog(value ?: start, { open = false }) { onChange(it) }
}

@Composable
private fun PickRow(label: String, value: String?, icon: @Composable () -> Unit, onClear: (() -> Unit)?, onClick: () -> Unit) = Column {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value ?: "None", color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
        if (value != null && onClear != null) IconButton(onClear) { Icon(Icons.Default.Close, "Clear $label") } else Box(Modifier.padding(12.dp)) { icon() }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Picker(label: String, options: List<T>, selected: T?, name: (T) -> String, none: String, onSelect: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(
            selected?.let(name) ?: none, {}, Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable), readOnly = true, singleLine = true,
            label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, shape = MaterialTheme.shapes.medium,
        )
        ExposedDropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(none) }, { onSelect(null); open = false })
            options.forEach { o -> DropdownMenuItem({ Text(name(o)) }, { onSelect(o); open = false }) }
        }
    }
}
