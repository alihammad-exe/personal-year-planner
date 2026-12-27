package com.agon.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.agon.app.domain.Goal
import com.agon.app.domain.Milestone
import com.agon.app.domain.PlanItem
import com.agon.app.domain.Progress
import com.agon.app.domain.Task
import com.agon.app.ui.AppDialog
import com.agon.app.ui.Formats
import com.agon.app.ui.PlanState
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.theme.Swatches
import com.agon.app.ui.theme.itemColor
import com.agon.app.ui.theme.parseHex
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(initial: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), yearRange = 1900..2999)
    DatePickerDialog(
        onDismiss,
        confirmButton = {
            TextButton({ state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; onDismiss() }, enabled = state.selectedDateMillis != null) { Text("Choose") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute)
    AlertDialog(
        onDismiss, { TextButton({ onPick(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("Choose") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }, title = { Text("Choose a time") }, text = { TimePicker(state) },
    )
}

@Composable
fun YearStepper(year: Int, modifier: Modifier = Modifier, onYear: (Int) -> Unit) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    IconButton({ onYear(year - 1) }, enabled = year > 1900) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous year") }
    Text("$year", style = MaterialTheme.typography.titleMedium)
    IconButton({ onYear(year + 1) }, enabled = year < 2999) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next year") }
}

@Composable
fun MonthDialog(initial: YearMonth, onDismiss: () -> Unit, onPick: (YearMonth) -> Unit) {
    var year by remember { mutableIntStateOf(initial.year) }
    AlertDialog(
        onDismiss, { TextButton(onDismiss) { Text("Close") } },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                YearStepper(year) { year = it }
                Month.entries.chunked(3).forEach { row ->
                    Row {
                        row.forEach { m ->
                            val on = initial == YearMonth.of(year, m)
                            Box(
                                Modifier.weight(1f).padding(3.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                    .selectable(on, role = Role.Button) { onPick(YearMonth.of(year, m)); onDismiss() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(m.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPicker(selected: String, onSelect: (String) -> Unit) {
    val preset = Swatches.any { it.first.equals(selected, true) }
    var custom by remember { mutableStateOf(!preset && selected.isNotBlank()) }
    Column {
        FlowRow {
            Swatches.forEach { (hex, name) -> Swatch(itemColor(hex), name, hex.equals(selected, true)) { custom = false; onSelect(hex) } }
        }
        TextButton({ custom = !custom }) { Text(if (custom) "Hide custom colour" else "Custom colour") }
        if (custom) {
            val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(parseHex(selected).toArgb(), it) }
            fun emit(h: Float, s: Float, v: Float) = onSelect("#%06X".format(Locale.ROOT, Color.hsv(h.coerceIn(0f, 359.9f), s, v).toArgb() and 0xFFFFFF))
            var h by remember { mutableStateOf(hsv[0]) }
            var s by remember { mutableStateOf(hsv[1]) }
            var v by remember { mutableStateOf(hsv[2]) }
            val c = itemColor(selected)
            listOf(
                Triple("Hue", h / 360f) { x: Float -> h = x * 360f },
                Triple("Strength", s) { x: Float -> s = x },
                Triple("Brightness", v) { x: Float -> v = x.coerceAtLeast(.2f) },
            ).forEach { (label, value, set) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.fillMaxWidth(.28f), style = MaterialTheme.typography.bodyMedium)
                    Slider(value, { set(it); emit(h, s, v) }, Modifier.semantics { contentDescription = label }, colors = SliderDefaults.colors(thumbColor = c, activeTrackColor = c))
                }
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, name: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(CircleShape).selectable(on, role = Role.RadioButton, onClick = onClick).semantics { contentDescription = name }, contentAlignment = Alignment.Center,
) {
    Box(
        Modifier.size(32.dp).then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape).padding(4.dp) else Modifier).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.background) }
}

/** Reschedule and delete, reachable from every list. */
@Composable
fun ItemDialogs(dialog: AppDialog?, plan: PlanState?, vm: PlannerViewModel, onDeleted: (PlanItem) -> Unit) {
    val close = { vm.dialog.value = null }
    when (dialog) {
        null -> Unit
        is AppDialog.Reschedule -> {
            var picking by remember { mutableStateOf(false) }
            val item = dialog.item
            val current = when (item) { is Task -> item.day; is Milestone -> item.due ?: item.startDate; is Goal -> item.deadline ?: item.endDate ?: item.startDate }
            val today = plan?.today ?: LocalDate.now()
            if (picking) DateDialog(current ?: today, close) { vm.reschedule(item, it) }
            else AlertDialog(
                close, { TextButton({ picking = true }) { Text("Pick a date") } }, dismissButton = { TextButton(close) { Text("Cancel") } },
                title = { Text("Reschedule") },
                text = {
                    Column {
                        Text(item.title + (current?.let { ", now ${Formats.relative(it, today)}" } ?: ""), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                        listOf("Today" to today, "Tomorrow" to today.plusDays(1), "A week later" to (current ?: today).plusWeeks(1), "A month later" to (current ?: today).plusMonths(1)).forEach { (label, d) ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { vm.reschedule(item, d); close() }.heightIn(min = 48.dp).padding(horizontal = 8.dp),
                                Arrangement.SpaceBetween, Alignment.CenterVertically,
                            ) {
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                                Text(d.format(Formats.dayMonth), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
                            }
                        }
                    }
                },
            )
        }
        is AppDialog.Delete -> {
            val item = dialog.item
            val contents = plan != null && when (item) { is Goal -> Progress.hasChildren(item, plan.bundle); is Milestone -> Progress.hasChildren(item, plan.bundle); is Task -> false }
            val inside = if (item is Goal) "milestones and tasks" else "tasks"
            fun go(all: Boolean) { vm.delete(item, all); close(); onDeleted(item) }
            AlertDialog(
                close,
                {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton({ go(false) }) { Text(if (contents) "Delete, keep its $inside" else "Delete") }
                        if (contents) TextButton({ go(true) }) { Text("Delete with its $inside") }
                        TextButton(close) { Text("Cancel") }
                    }
                },
                title = { Text("Delete ${item.type.label.lowercase()}?") },
                text = { Text("\u201C${item.title}\u201D and its Markdown file move to the archive. You can restore it from About, Archive.") },
            )
        }
    }
}
