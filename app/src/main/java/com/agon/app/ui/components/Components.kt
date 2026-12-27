package com.agon.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import com.agon.app.domain.ActivityState
import com.agon.app.domain.Goal
import com.agon.app.domain.Marker
import com.agon.app.domain.Milestone
import com.agon.app.domain.PlanItem
import com.agon.app.domain.Priority
import com.agon.app.domain.Progress
import com.agon.app.domain.Task
import com.agon.app.ui.AppDialog
import com.agon.app.ui.Formats
import com.agon.app.ui.PlanState
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.theme.itemColor
import com.agon.app.ui.theme.LocalDark
import com.agon.app.ui.theme.priorityColor
import kotlin.math.roundToInt

/** Shared item actions, so every list behaves the same. */
class ItemActions(val vm: PlannerViewModel, val open: (PlanItem) -> Unit, val edit: (PlanItem) -> Unit)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

@Composable
fun EmptyText(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.fillMaxWidth().padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) = TopAppBar(
    title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
    actions = actions, windowInsets = WindowInsets(0),
    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background),
)

@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "progress")
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        if (f > 0f) drawRoundRect(color, size = Size((size.width * f).coerceAtLeast(size.height), size.height), cornerRadius = r)
    }
}

@Composable
fun Ring(fraction: Float, color: Color, modifier: Modifier = Modifier, stroke: Dp = 4.dp, content: @Composable () -> Unit = {}) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "ring")
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = stroke.toPx()
            val tl = Offset(w / 2, w / 2)
            val s = Size(size.width - w, size.height - w)
            drawArc(track, 0f, 360f, false, tl, s, style = Stroke(w))
            if (f > 0f) drawArc(color, -90f, 360f * f, false, tl, s, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

/** Pill switcher used for calendar views, plan tabs and progress scales. */
@Composable
fun <T> Segments(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 3.dp).selectableGroup()) {
        options.forEach { o ->
            val on = o == selected
            val bg by animateColorAsState(if (on) (if (LocalDark.current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest) else Color.Transparent, label = "segment")
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).selectable(on, role = Role.Tab) { onSelect(o) }.padding(vertical = 5.dp)
                    .clip(RoundedCornerShape(9.dp)).background(bg).padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, autoSize = TextAutoSize.StepBased(9.sp, MaterialTheme.typography.labelLarge.fontSize))
            }
        }
    }
}

@Composable
fun RoundCheck(checked: Boolean, color: Color, label: String, onChange: (Boolean) -> Unit) {
    val fill by animateColorAsState(if (checked) color else Color.Transparent, label = "check")
    Box(
        Modifier.size(48.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(color).padding(2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).background(fill), contentAlignment = Alignment.Center) {
            if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.background)
        }
    }
}

/** Shape shows the kind, treatment shows the state, so colour is never the only signal. */
fun DrawScope.marker(kind: Marker, state: ActivityState, color: Color, muted: Color, error: Color) {
    val s = size.minDimension
    if (state == ActivityState.DONE) {
        val p = Path().apply { moveTo(s * .08f, s * .55f); lineTo(s * .38f, s * .85f); lineTo(s * .95f, s * .18f) }
        drawPath(p, muted, style = Stroke(s * .2f, cap = StrokeCap.Round))
        return
    }
    val overdue = state == ActivityState.OVERDUE
    val c = if (overdue) error else color
    val style = if (overdue) Stroke(s * .24f) else Fill
    val i = if (overdue) s * .12f else 0f
    when (kind) {
        Marker.TASK -> drawCircle(c, s / 2 - i, style = style)
        Marker.MILESTONE -> drawPath(Path().apply { moveTo(s / 2, i); lineTo(s - i, s / 2); lineTo(s / 2, s - i); lineTo(i, s / 2); close() }, c, style = style)
        Marker.DEADLINE -> drawPath(Path().apply { moveTo(s / 2, i + s * .04f); lineTo(s - i, s * .94f - i); lineTo(i, s * .94f - i); close() }, c, style = style)
    }
}

@Composable
fun MarkerIcon(kind: Marker, state: ActivityState, color: Color, size: Dp = 7.dp) {
    val muted = MaterialTheme.colorScheme.outline
    val error = MaterialTheme.colorScheme.error
    Canvas(Modifier.size(size)) { marker(kind, state, color, muted, error) }
}

@Composable
fun PriorityTag(p: Priority) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Outlined.Flag, null, Modifier.size(14.dp), tint = priorityColor(p))
    Text(" ${p.label}", style = MaterialTheme.typography.bodySmall, color = priorityColor(p))
}

/** One goal, milestone or task in any list. Parents with children show a ring because their completion is calculated. */
@Composable
fun ItemRow(item: PlanItem, plan: PlanState, actions: ItemActions, modifier: Modifier = Modifier, meta: String? = null, showDate: Boolean = true) {
    val color = itemColor(plan.colorOf(item))
    val done = when (item) { is Goal -> item.isDone; is Milestone -> item.isDone; is Task -> item.done }
    val parent = when (item) { is Goal -> Progress.hasChildren(item, plan.bundle); is Milestone -> Progress.hasChildren(item, plan.bundle); is Task -> false }
    val due = when (item) { is Goal -> item.deadline ?: item.endDate; is Milestone -> item.due; is Task -> item.deadline ?: item.date }
    val overdue = !done && due != null && due < plan.today
    val priority = when (item) { is Goal -> item.priority; is Milestone -> item.priority; is Task -> item.priority }
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.open(item) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (parent) {
            val tally = if (item is Goal) Progress.goal(item, plan.bundle.milestones, plan.bundle.tasks) else Progress.milestone(item as Milestone, plan.bundle.tasks)
            Box(Modifier.size(48.dp).semantics { contentDescription = "${tally.percent} percent complete" }, contentAlignment = Alignment.Center) {
                Ring(tally.fraction, color, Modifier.size(24.dp), 3.5.dp) { if (done) Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = color) }
            }
        } else RoundCheck(done, color, if (done) "Reopen ${item.title}" else "Complete ${item.title}") { actions.vm.setDone(item, it) }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(
                item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (done) TextDecoration.LineThrough else null,
            )
            val bits = buildList {
                meta?.let { add(it) }
                if (item is Task && item.time != null) add(item.time.format(Formats.time))
                if (showDate) {
                    if (item is Task && item.date != null) add(Formats.relative(item.date, plan.today))
                    val deadline = when (item) { is Goal -> item.deadline ?: item.endDate; is Milestone -> item.due; is Task -> item.deadline }
                    if (deadline != null) add("Due ${Formats.relative(deadline, plan.today)}")
                }
                if (item is Task) plan.milestones[item.milestoneId]?.let { add(it.title) } ?: plan.goals[item.goalId]?.let { add(it.title) }
                if (item is Milestone) plan.goals[item.goalId]?.let { add(it.title) }
            }
            if (overdue || bits.isNotEmpty()) Text(
                (if (overdue) "Overdue" + (if (bits.isEmpty()) "" else " \u00B7 ") else "") + bits.joinToString(" \u00B7 "),
                style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!done && priority >= Priority.HIGH) Icon(Icons.Outlined.Flag, "${priority.label} priority", Modifier.size(18.dp), tint = priorityColor(priority))
        ItemMenu(item, actions)
    }
}

@Composable
fun ItemMenu(item: PlanItem, actions: ItemActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Default.MoreVert, "Options for ${item.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("Edit") }, { open = false; actions.edit(item) }, leadingIcon = { Icon(Icons.Outlined.Edit, null) })
            DropdownMenuItem({ Text("Reschedule") }, { open = false; actions.vm.dialog.value = AppDialog.Reschedule(item) }, leadingIcon = { Icon(Icons.Outlined.EventRepeat, null) })
            DropdownMenuItem({ Text("Delete") }, { open = false; actions.vm.dialog.value = AppDialog.Delete(item) }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) })
        }
    }
}

data class ChartBar(val label: String, val fraction: Float, val highlight: Boolean = false, val empty: Boolean = false)

/** Percent bars with a label under each. [description] carries the same data for screen readers. */
@Composable
fun BarChart(bars: List<ChartBar>, color: Color, soft: Color, description: String, modifier: Modifier = Modifier, onClick: (Int) -> Unit) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Row(modifier.fillMaxWidth().semantics { contentDescription = description }, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEachIndexed { i, b ->
            val f by animateFloatAsState(b.fraction, label = "bar")
            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onClick(i) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (b.empty) "\u2013" else "${(b.fraction * 100).roundToInt()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Canvas(Modifier.padding(vertical = 4.dp).width(18.dp).height(110.dp)) {
                    val r = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx())
                    drawRoundRect(track, cornerRadius = r)
                    if (f > 0f) drawRoundRect(if (b.highlight) color else soft, Offset(0f, size.height * (1 - f)), Size(size.width, size.height * f), r)
                }
                Text(
                    b.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 1,
                    color = if (b.highlight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
