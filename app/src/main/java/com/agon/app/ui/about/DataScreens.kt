package com.agon.app.ui.about

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agon.app.data.ImportCandidate
import com.agon.app.data.ImportMode
import com.agon.app.domain.PlanItem
import com.agon.app.ui.Formats
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.components.BackBar
import com.agon.app.ui.components.EmptyText
import com.agon.app.ui.components.SectionTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId

private fun share(context: Context, file: File, type: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}

@Composable
fun DataScreen(vm: PlannerViewModel, onBack: () -> Unit) {
    val status by vm.syncStatus.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val workspaces by vm.workspaces.collectAsStateWithLifecycle()
    val backups by vm.backups.collectAsStateWithLifecycle()
    val candidates by vm.candidates.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Saveable, because the system picker may outlive this screen.
    var exportId by rememberSaveable { mutableStateOf("") }
    val ids = exportId.ifBlank { null }?.let { listOf(it) }
    var removing by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(Unit) { vm.refreshBackups() }

    val zipOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let { u -> vm.exportZip(u, ids) } }
    val folderOut = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let { u -> vm.exportFolder(u, ids) } }
    val zipIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::scanZip) }
    val folderIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::scanFolder) }
    val link = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::linkFolder) }

    Column(Modifier.fillMaxSize()) {
        BackBar("Data and backups", onBack)
        if (busy != null) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("$busy\u2026", Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodyMedium) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            SectionTitle("Markdown sync") { TextButton(vm::syncNow, enabled = busy == null) { Text("Sync now") } }
            Text(
                when {
                    status.running -> "Writing files\u2026"
                    status.errors.isNotEmpty() -> "Some files could not be written. The app keeps your changes and tries again."
                    status.finishedAt != null -> "Up to date, checked at ${status.finishedAt!!.toLocalTime().format(Formats.time)}. Every change is written automatically."
                    else -> "Every change is written automatically."
                },
                style = MaterialTheme.typography.bodyMedium, color = if (status.errors.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            status.errors.take(3).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            status.warnings.take(5).forEach { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall) }
            if (status.conflicts.isNotEmpty()) {
                Text("The same text was changed in two places. Both versions were kept:", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                status.conflicts.takeLast(5).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            SectionTitle("Linked folder", Modifier.padding(top = 16.dp))
            if (prefs.linkedFolder.isBlank()) {
                Text("Keep a second copy in a folder you choose, for example an Obsidian vault. Edits made there come back into the app. Use an empty folder or one with earlier planner files.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Action(Icons.Outlined.CreateNewFolder, "Link a folder", busy == null) { link.launch(null) }
            } else {
                Text(android.net.Uri.parse(prefs.linkedFolder).lastPathSegment.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                Text("Synchronised after every change and when you open the app.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(vm::unlinkFolder, contentPadding = PaddingValues(0.dp)) { Text("Unlink folder") }
            }

            SectionTitle("Export", Modifier.padding(top = 16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                FilterChip(exportId.isBlank(), { exportId = "" }, { Text("All workspaces") })
                workspaces.forEach { w -> FilterChip(exportId == w.id, { exportId = w.id }, { Text(w.name) }) }
            }
            val label = workspaces.find { it.id == exportId }?.dirName ?: "Year-Planner"
            Action(Icons.Outlined.FolderZip, "Save as ZIP", busy == null) { zipOut.launch(vm.fileName(label)) }
            Action(Icons.Outlined.Folder, "Save as a folder of Markdown files", busy == null) { folderOut.launch(null) }

            SectionTitle("Import and restore", Modifier.padding(top = 16.dp))
            Action(Icons.Outlined.UploadFile, "From a ZIP file", busy == null) { zipIn.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
            Action(Icons.Outlined.FolderOpen, "From a Markdown folder", busy == null) { folderIn.launch(null) }

            SectionTitle("Backups on this device", Modifier.padding(top = 16.dp)) { TextButton(vm::createBackup, enabled = busy == null) { Text("Back up now") } }
            Text("Removed if you uninstall the app. Share or export a copy to keep it elsewhere.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (backups.isEmpty()) EmptyText("No backups yet.")
            backups.forEach { f ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name.removeSuffix(".zip"), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${(f.length() + 1023) / 1024} KB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton({ vm.scanBackup(f) }, enabled = busy == null) { Text("Restore") }
                    IconButton({ share(context, f, "application/zip") }) { Icon(Icons.Outlined.Share, "Share ${f.name}") }
                    IconButton({ removing = f }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${f.name}") }
                }
            }
        }
    }
    if (candidates.isNotEmpty()) ImportDialog(candidates, { vm.candidates.value = emptyList() }, vm::import)
    removing?.let { f ->
        AlertDialog({ removing = null }, { TextButton({ vm.deleteBackup(f); removing = null }) { Text("Delete backup") } }, dismissButton = { TextButton({ removing = null }) { Text("Cancel") } }, title = { Text("Delete this backup?") }, text = { Text("${f.name} cannot be recovered afterwards.") })
    }
}

@Composable
private fun Action(icon: ImageVector, text: String, enabled: Boolean, onClick: () -> Unit) = OutlinedButton(onClick, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = enabled, shape = MaterialTheme.shapes.medium) {
    Icon(icon, null, Modifier.padding(end = 10.dp)); Text(text, Modifier.weight(1f))
}

@Composable
private fun ImportDialog(found: List<ImportCandidate>, onClose: () -> Unit, onImport: (List<Pair<ImportCandidate, ImportMode>>) -> Unit) {
    val choice = remember(found) { mutableStateMapOf<Int, ImportMode?>().apply { found.forEachIndexed { i, c -> put(i, if (c.existing == null) ImportMode.RESTORE else ImportMode.COPY) } } }
    AlertDialog(
        onClose,
        { TextButton({ onImport(found.mapIndexedNotNull { i, c -> choice[i]?.let { c to it } }) }, enabled = choice.values.any { it != null }) { Text("Import") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } }, title = { Text(if (found.size == 1) "Import this workspace?" else "Import ${found.size} workspaces?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                found.forEachIndexed { i, c ->
                    val b = c.result.bundle
                    Text(b.workspace.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                    Text("${b.goals.size} goals, ${b.milestones.size} milestones, ${b.tasks.size} tasks (${b.tasks.count { it.done }} done)", style = MaterialTheme.typography.bodyMedium)
                    val options = if (c.existing == null) listOf(ImportMode.RESTORE to "Import", null to "Skip")
                    else listOf(ImportMode.COPY to "Add as a separate copy", ImportMode.REPLACE to "Replace the one in the app. A backup of it is saved first.", null to "Skip")
                    options.forEach { (mode, text) ->
                        Row(Modifier.fillMaxWidth().clickable { choice[i] = mode }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(choice[i] == mode, { choice[i] = mode }); Text(text) }
                    }
                    c.result.warnings.take(5).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (c.result.warnings.size > 5) Text("and ${c.result.warnings.size - 5} more notes", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
    )
}

/** Lists one folder of the app's Markdown copy, or shows a file. */
@Composable
fun FilesScreen(vm: PlannerViewModel, path: String, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val status by vm.syncStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val file = remember(path) { if (path.isEmpty()) vm.local.root else vm.local.file(path) }
    if (path.endsWith(".md")) {
        val text by produceState<String?>(null, path, status.finishedAt) { value = withContext(Dispatchers.IO) { vm.local.read(path) ?: "This file no longer exists." } }
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { it?.let { u -> vm.saveCopy(file, u) } }
        Column(Modifier.fillMaxSize()) {
            BackBar(file.name, onBack) {
                IconButton({ share(context, file, "text/markdown") }, enabled = file.exists()) { Icon(Icons.Outlined.Share, "Share") }
                IconButton({ save.launch(file.name) }, enabled = file.exists()) { Icon(Icons.Outlined.SaveAlt, "Save a copy") }
            }
            Text(path, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionContainer(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(text.orEmpty(), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            }
        }
        return
    }
    val entries by produceState<List<File>?>(null, path, status.finishedAt) {
        value = withContext(Dispatchers.IO) { file.listFiles().orEmpty().filter { !it.name.startsWith(".") }.sortedWith(compareBy({ it.isFile }, { it.name })) }
    }
    Column(Modifier.fillMaxSize()) {
        BackBar(if (path.isEmpty()) "Markdown files" else file.name, onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp)) {
            if (entries?.isEmpty() == true) item { EmptyText("No files here yet.") }
            items(entries.orEmpty(), key = { it.name }) { f ->
                NavLine(if (f.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description, f.name, null) { onOpen(if (path.isEmpty()) f.name else "$path/${f.name}") }
            }
        }
    }
}

@Composable
fun ArchiveScreen(vm: PlannerViewModel, onBack: () -> Unit) {
    val plan by vm.plan.collectAsStateWithLifecycle()
    var forever by remember { mutableStateOf<PlanItem?>(null) }
    Column(Modifier.fillMaxSize()) {
        BackBar("Archive", onBack)
        val items = plan?.archived.orEmpty()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp)) {
            item { Text("Deleted items from \u201C${plan?.ws?.name.orEmpty()}\u201D. Nothing is removed until you choose to.", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (items.isEmpty()) item { EmptyText("The archive is empty.") }
            items(items, key = { it.id }) { i ->
                Row(Modifier.fillMaxWidth().animateItem().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(i.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${i.type.label}, deleted ${Instant.ofEpochSecond(i.archivedAt ?: 0).atZone(ZoneId.systemDefault()).toLocalDate().format(Formats.withYear)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton({ vm.restore(i) }) { Text("Restore") }
                    IconButton({ forever = i }) { Icon(Icons.Outlined.DeleteOutline, "Delete ${i.title} permanently") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
    forever?.let { i ->
        AlertDialog({ forever = null }, { TextButton({ vm.deleteForever(i); forever = null }) { Text("Delete permanently") } }, dismissButton = { TextButton({ forever = null }) { Text("Cancel") } }, title = { Text("Delete permanently?") }, text = { Text("\u201C${i.title}\u201D and its Markdown file cannot be recovered afterwards, except from a backup.") })
    }
}

@Composable
fun GuideScreen(onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    BackBar("Planning guide", onBack)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
        listOf(
            "Plan the year" to "In Plans, choose the year and write one sentence about what it is for. Add three to five goals or projects. Give each a colour; everything that belongs to it uses that colour in the calendar.",
            "Organise the months" to "Open a goal and add a milestone for each step, one or two per month. A milestone is a result you can see, such as \u201CFirst draft finished\u201D. Its deadline appears in the calendar.",
            "Carry out the weeks" to "Once a week, open the Week view and give each milestone its next tasks. Leave space: five finished tasks are better than fifteen that move to the next week.",
            "Look after the day" to "The calendar opens on the current month. Tap a date to see its tasks, tick them off, or use the menu to reschedule. Unfinished tasks stay until you complete, move or delete them.",
            "Look back" to "Progress shows each week, month and year. When a period ends, its result is kept, so moving a late task does not change your history. Add a short reflection under Focus and notes.",
            "How progress is counted" to "A milestone is the share of its tasks that are done. A goal is the share of its milestones that are done. Items without anything inside are completed by hand.",
            "Your files" to "Every workspace is a folder of Markdown files. You can edit titles, dates, notes and checkboxes in Obsidian, VS Code or any text editor through a linked folder. If both sides change the same text, the app's version stays and the other is kept in Archive/Conflicts. Delete items in the app; a file removed from the folder is written again.",
            "Move to another device" to "In Data and backups, save a ZIP of all workspaces and open it with \u201CFrom a ZIP file\u201D on the other device. Goals, links, notes, dates and completed tasks come back as they were.",
        ).forEach { (h, t) ->
            Text(h, Modifier.padding(top = 18.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
            Text(t, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
