package com.agon.app.ui.plans

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agon.app.domain.Goal
import com.agon.app.domain.ItemType
import com.agon.app.domain.Milestone
import com.agon.app.domain.PlanItem
import com.agon.app.domain.Progress
import com.agon.app.domain.Task
import com.agon.app.ui.AppDialog
import com.agon.app.ui.Formats
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.components.BackBar
import com.agon.app.ui.components.Bar
import com.agon.app.ui.components.EmptyText
import com.agon.app.ui.components.ItemActions
import com.agon.app.ui.components.ItemRow
import com.agon.app.ui.components.PriorityTag
import com.agon.app.ui.components.SectionTitle
import com.agon.app.ui.edit.Preset
import com.agon.app.ui.theme.itemColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun DetailScreen(vm: PlannerViewModel, id: String, actions: ItemActions, onBack: () -> Unit, onAdd: (ItemType, Preset) -> Unit, onFile: (String) -> Unit) {
    val plan by vm.plan.collectAsStateWithLifecycle()
    val p = plan ?: return
    val item = p.find(id)
    Column(Modifier.fillMaxSize()) {
        BackBar(item?.let { if (it is Goal && it.project) "Project" else it.type.label } ?: "Not found", onBack) {
            if (item != null && item.archivedAt == null) {
                IconButton({ onFile("${p.ws.dirName}/${item.path}") }) { Icon(Icons.Outlined.Description, "Open Markdown file") }
                IconButton({ actions.edit(item) }) { Icon(Icons.Outlined.Edit, "Edit") }
                IconButton({ vm.dialog.value = AppDialog.Delete(item) }) { Icon(Icons.Outlined.DeleteOutline, "Delete") }
            }
        }
        if (item == null || item.archivedAt != null) {
            EmptyText(if (item == null) "This item no longer exists." else "This item is in the archive.", Modifier.padding(16.dp))
            if (item != null) TextButton({ vm.restore(item) }, Modifier.padding(horizontal = 8.dp)) { Text("Restore") }
            return@Column
        }
        val color = itemColor(p.colorOf(item))
        val done = when (item) { is Goal -> item.isDone; is Milestone -> item.isDone; is Task -> item.done }
        val calculated = when (item) { is Goal -> Progress.hasChildren(item, p.bundle); is Milestone -> Progress.hasChildren(item, p.bundle); is Task -> false }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item {
                Text(item.title, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.headlineMedium, textDecoration = if (done && item is Task) TextDecoration.LineThrough else null)
                if (item !is Task) {
                    val tally = if (item is Goal) Progress.goal(item, p.bundle.milestones, p.bundle.tasks) else Progress.milestone(item as Milestone, p.bundle.tasks)
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Bar(tally.fraction, color, Modifier.weight(1f), 8.dp)
                        Text("${tally.percent}%", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleSmall)
                    }
                    if (calculated) Text(
                        "${tally.done} of ${tally.total} ${if (item is Goal && p.bundle.milestones.any { it.goalId == item.id }) "milestones" else "tasks"} done",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(Modifier.padding(vertical = 10.dp)) {
                    if (!calculated) {
                        if (done) OutlinedButton({ vm.setDone(item, false) }, Modifier.padding(end = 8.dp)) { Text("Reopen") }
                        else Button({ vm.setDone(item, true) }, Modifier.padding(end = 8.dp)) { Text("Mark complete") }
                    }
                    OutlinedButton({ vm.dialog.value = AppDialog.Reschedule(item) }) { Text("Reschedule") }
                }
                Facts(item, p.today) { gid -> p.goals[gid]?.let(actions.open) ?: p.milestones[gid]?.let(actions.open) }
                fun name(i: String?) = p.goals[i]?.title ?: p.milestones[i]?.title
                when (item) {
                    is Milestone -> name(item.goalId)?.let { LinkRow("Goal", it) { actions.open(p.goals.getValue(item.goalId!!)) } }
                    is Task -> {
                        name(item.milestoneId)?.let { LinkRow("Milestone", it) { actions.open(p.milestones.getValue(item.milestoneId!!)) } }
                        name(item.goalId)?.let { LinkRow("Goal", it) { actions.open(p.goals.getValue(item.goalId!!)) } }
                    }
                    is Goal -> Unit
                }
                TextBlock("Description", item.description)
                TextBlock("Notes", item.notes)
            }
            if (item is Goal) {
                val ms = p.bundle.milestones.filter { it.goalId == item.id }.sortedBy { it.month }
                item { SectionTitle("Milestones", Modifier.padding(top = 12.dp)) { TextButton({ onAdd(ItemType.MILESTONE, Preset(goalId = item.id)) }) { Text("Add milestone") } } }
                if (ms.isEmpty()) item { EmptyText("Break this goal into monthly steps.") }
                items(ms, key = { it.id }) { ItemRow(it, p, actions, Modifier.animateItem(), meta = it.month.format(Formats.month)) }
            }
            if (item !is Task) {
                val tasks = p.bundle.tasks.filter { if (item is Goal) it.goalId == item.id && it.milestoneId == null else it.milestoneId == item.id }
                item {
                    SectionTitle(if (item is Goal) "Tasks without a milestone" else "Tasks", Modifier.padding(top = 12.dp)) {
                        TextButton({ onAdd(ItemType.TASK, if (item is Goal) Preset(goalId = item.id) else Preset(milestoneId = item.id, date = (item as Milestone).month.atDay(1).takeIf { it > p.today })) }) { Text("Add task") }
                    }
                }
                if (tasks.isEmpty()) item { EmptyText(if (item is Goal) "None." else "Add tasks and progress is calculated for you.") }
                items(tasks, key = { it.id }) { ItemRow(it, p, actions, Modifier.animateItem()) }
            }
        }
    }
}

@Composable
private fun Facts(item: PlanItem, today: LocalDate, open: (String) -> Unit) {
    fun at(s: Long?) = s?.let { Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()).toLocalDate().format(Formats.withYear) }
    val rows = when (item) {
        is Goal -> listOf("Year" to "${item.year}", "Category" to item.category.ifBlank { null }, "Status" to item.status.label, "Starts" to item.startDate?.format(Formats.long), "Ends" to item.endDate?.format(Formats.long), "Deadline" to item.deadline?.format(Formats.long), "Completed" to at(item.completedAt))
        is Milestone -> listOf("Month" to item.month.format(Formats.month), "Status" to item.status.label, "Starts" to item.startDate?.format(Formats.long), "Ends" to item.endDate?.format(Formats.long), "Deadline" to item.deadline?.format(Formats.long), "Completed" to at(item.completedAt))
        is Task -> listOf(
            "Scheduled" to (item.date?.format(Formats.long)?.let { d -> item.time?.let { "$d, ${it.format(Formats.time)}" } ?: d } ?: "No date"),
            "Deadline" to item.deadline?.format(Formats.long), "Status" to if (item.done) "Completed" else if (item.isOverdue(today)) "Overdue" else "To do", "Completed" to at(item.completedAt),
        )
    }
    val priority = when (item) { is Goal -> item.priority; is Milestone -> item.priority; is Task -> item.priority }
    Column {
        rows.forEach { (k, v) -> if (v != null) FactRow(k) { Text(v, style = MaterialTheme.typography.bodyMedium, color = if (v == "Overdue") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) } }
        FactRow("Priority") { PriorityTag(priority) }
    }
}

@Composable
private fun FactRow(label: String, value: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(.35f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.weight(.65f)) { value() }
}

@Composable
private fun LinkRow(label: String, value: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(.35f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.weight(.65f)) { TextButton(onClick, contentPadding = PaddingValues(0.dp)) { Text(value) } }
}

@Composable
private fun TextBlock(title: String, text: String) {
    if (text.isBlank()) return
    Text(title, Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
    SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge) }
}
