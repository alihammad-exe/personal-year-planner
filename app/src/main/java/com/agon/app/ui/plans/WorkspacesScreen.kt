package com.agon.app.ui.plans

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agon.app.domain.Workspace
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.components.BackBar
import com.agon.app.ui.components.ColorPicker
import com.agon.app.ui.components.SectionTitle
import com.agon.app.ui.edit.Field
import com.agon.app.ui.theme.Swatches
import com.agon.app.ui.theme.itemColor

@Composable
fun WorkspacesScreen(vm: PlannerViewModel, onBack: () -> Unit) {
    val all by vm.workspaces.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Workspace?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Workspace?>(null) }
    Column(Modifier.fillMaxSize()) {
        BackBar("Workspaces", onBack) { TextButton({ creating = true }) { Text("New") } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            item { Text("Each workspace keeps its own goals, calendar, history and Markdown folder.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp)) }
            items(all.filter { it.archivedAt == null }, key = { it.id }) { ws ->
                WorkspaceRow(ws, ws.id == prefs.activeWorkspace, { vm.switchTo(ws); onBack() }, { editing = ws }, { vm.archiveWorkspace(ws, true) }, { deleting = ws })
            }
            val archived = all.filter { it.archivedAt != null }
            if (archived.isNotEmpty()) item { SectionTitle("Archived", Modifier.padding(top = 16.dp)) }
            items(archived, key = { it.id }) { ws -> WorkspaceRow(ws, false, null, { editing = ws }, { vm.archiveWorkspace(ws, false) }, { deleting = ws }) }
        }
    }
    if (creating || editing != null) WorkspaceDialog(editing, { creating = false; editing = null }) { name, desc, color ->
        editing?.let { vm.saveWorkspace(it.copy(name = name.trim(), description = desc, color = color)) } ?: vm.createWorkspace(name, desc, color)
    }
    deleting?.let { ws ->
        AlertDialog(
            { deleting = null }, { TextButton({ vm.deleteWorkspace(ws); deleting = null }) { Text("Back up and delete") } }, dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
            title = { Text("Delete \u201C${ws.name}\u201D?") },
            text = { Text("Its goals, tasks, history and Markdown folder are removed, also from a linked folder. A ZIP backup is saved first, and you can restore it from Data and backups.") },
        )
    }
}

@Composable
private fun WorkspaceRow(ws: Workspace, active: Boolean, onOpen: (() -> Unit)?, onEdit: () -> Unit, onArchive: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background)
            .then(if (onOpen != null) Modifier.clickable(onClickLabel = "Switch to this workspace", onClick = onOpen) else Modifier).heightIn(min = 60.dp).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(itemColor(ws.color)), contentAlignment = Alignment.Center) { if (active) Icon(Icons.Rounded.Check, "Open now", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.background) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(ws.name, style = MaterialTheme.typography.titleMedium)
            if (ws.description.isNotBlank()) Text(ws.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Options for ${ws.name}") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Rename or edit") }, { menu = false; onEdit() })
                DropdownMenuItem({ Text(if (ws.archivedAt == null) "Archive" else "Bring back") }, { menu = false; onArchive() })
                DropdownMenuItem({ Text("Delete") }, { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun WorkspaceDialog(ws: Workspace?, onClose: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf(ws?.name.orEmpty()) }
    var desc by remember { mutableStateOf(ws?.description.orEmpty()) }
    var color by remember { mutableStateOf(ws?.color ?: Swatches[2].first) }
    AlertDialog(
        onClose, { TextButton({ onSave(name, desc, color); onClose() }, enabled = name.isNotBlank()) { Text(if (ws == null) "Create" else "Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } }, title = { Text(if (ws == null) "New workspace" else "Edit workspace") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                Field("Name", name, single = true) { name = it }
                Field("Description", desc) { desc = it }
                ColorPicker(color) { color = it }
            }
        },
    )
}
