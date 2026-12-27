package com.agon.app.ui.about

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Workspaces
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agon.app.reminders.Reminders
import com.agon.app.ui.Formats
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.components.SectionTitle
import com.agon.app.ui.components.Segments
import com.agon.app.ui.components.TimeDialog
import java.time.LocalTime

const val AUTHOR_URL = "https://alihammad-exe.github.io/"

@Composable
fun AboutScreen(vm: PlannerViewModel, go: (String) -> Unit) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.updatePrefs { it.copy(reminders = true) }
        else vm.say("Notifications are turned off for this app", "Settings") {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    var clock by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 24.dp)) {
        Text("About", style = MaterialTheme.typography.headlineSmall)
        Text("Year Planner ${context.packageManager.getPackageInfo(context.packageName, 0).versionName}. Free, without ads or accounts. Your plans stay on this device as Markdown files you own.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionTitle("Appearance", Modifier.padding(top = 20.dp))
        Segments(listOf(false, true), prefs.dark, { if (it) "Dark \u2013 Midnight" else "Light \u2013 Calm" }) { v -> vm.updatePrefs { it.copy(dark = v) } }

        SectionTitle("Week starts on", Modifier.padding(top = 20.dp))
        Segments(listOf(false, true), prefs.sundayStart, { if (it) "Sunday" else "Monday" }) { v -> vm.updatePrefs { it.copy(sundayStart = v) } }

        SectionTitle("Reminders", Modifier.padding(top = 20.dp))
        Toggle("Daily reminders", "One summary a day, on this device only", prefs.reminders) { on ->
            when {
                !on -> vm.updatePrefs { it.copy(reminders = false) }
                Reminders.allowed(context) -> vm.updatePrefs { it.copy(reminders = true) }
                Build.VERSION.SDK_INT >= 33 -> ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> vm.say("Turn on notifications for Year Planner in Android settings")
            }
        }
        if (prefs.reminders) {
            LinkLine("Time of day", LocalTime.ofSecondOfDay(prefs.reminderMinute * 60L).format(Formats.time)) { clock = true }
            Toggle("Tasks", "Today's tasks, and 10 minutes before timed ones", prefs.remindTasks) { v -> vm.updatePrefs { it.copy(remindTasks = v) } }
            Toggle("Upcoming deadlines", "Up to ${prefs.deadlineLead} day${if (prefs.deadlineLead == 1) "" else "s"} ahead", prefs.remindDeadlines) { v -> vm.updatePrefs { it.copy(remindDeadlines = v) } }
            if (prefs.remindDeadlines) Segments(listOf(1, 2, 3, 7), prefs.deadlineLead, { if (it == 1) "1 day" else "$it days" }) { v -> vm.updatePrefs { it.copy(deadlineLead = v) } }
            Toggle("Overdue items", null, prefs.remindOverdue) { v -> vm.updatePrefs { it.copy(remindOverdue = v) } }
            Toggle("Daily planning", "A nudge when nothing is scheduled", prefs.remindPlanning) { v -> vm.updatePrefs { it.copy(remindPlanning = v) } }
        }

        SectionTitle("Your data", Modifier.padding(top = 20.dp))
        NavLine(Icons.Outlined.FolderCopy, "Data and backups", "Sync, export, import and restore") { go("data") }
        NavLine(Icons.Outlined.Folder, "Markdown files", "Browse, share or save single files") { go("files") }
        NavLine(Icons.Outlined.Archive, "Archive", "Restore deleted items") { go("archive") }
        NavLine(Icons.Outlined.Workspaces, "Workspaces", "Create, rename, archive or delete") { go("workspaces") }

        SectionTitle("Help", Modifier.padding(top = 20.dp))
        NavLine(Icons.AutoMirrored.Outlined.MenuBook, "Planning guide", "How years, months and weeks fit together") { go("guide") }

        Attribution(Modifier.fillMaxWidth().padding(top = 40.dp))
    }
    if (clock) TimeDialog(LocalTime.ofSecondOfDay(prefs.reminderMinute * 60L), { clock = false }) { t -> vm.updatePrefs { it.copy(reminderMinute = t.hour * 60 + t.minute) } }
}

@Composable
fun Attribution(modifier: Modifier = Modifier) {
    val link = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold), pressedStyle = SpanStyle(textDecoration = TextDecoration.Underline))
    Text(
        buildAnnotatedString {
            append("Made with \u2764\uFE0F by ")
            withLink(LinkAnnotation.Url(AUTHOR_URL, link)) { append("Ali Hammad") }
        },
        modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
}

@Composable
private fun Toggle(title: String, detail: String?, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    Switch(on, null)
}

@Composable
private fun LinkLine(title: String, value: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
fun NavLine(icon: ImageVector, title: String, detail: String?, onClick: () -> Unit) = Column {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
