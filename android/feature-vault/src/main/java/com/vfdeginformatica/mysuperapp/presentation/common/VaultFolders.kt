package com.vfdeginformatica.mysuperapp.presentation.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.VaultTree

const val VAULT_ROOT_LABEL = "Cofre"

/** Caminho da pasta aberta; tocar em um nível volta para ele. */
@Composable
fun VaultBreadcrumb(path: List<VaultFolder>, onOpen: (String?) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Crumb(VAULT_ROOT_LABEL, isCurrent = path.isEmpty()) { onOpen(null) }
        path.forEachIndexed { index, folder ->
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Crumb(folder.name, isCurrent = index == path.lastIndex) { onOpen(folder.id) }
        }
    }
}

@Composable
private fun Crumb(label: String, isCurrent: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
        color = if (isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
        maxLines = 1,
        modifier = Modifier
            .clickable(enabled = !isCurrent, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    )
}

/** Linha de pasta; [actions] são os itens do menu "⋮" (rótulo e ação). Sem ações o menu some. */
@Composable
fun VaultFolderRow(
    name: String,
    summary: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    actionsEnabled: Boolean = true,
    actions: List<Pair<String, () -> Unit>> = emptyList(),
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Default.Folder, contentDescription = "Pasta", tint = MaterialTheme.colorScheme.primary)
            Column(
                Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
            ) {
                Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (actions.isNotEmpty()) VaultRowMenu("Ações da pasta $name", actionsEnabled, actions)
        }
    }
}

@Composable
fun VaultRowMenu(description: String, enabled: Boolean, actions: List<Pair<String, () -> Unit>>) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, enabled = enabled) {
            Icon(Icons.Default.MoreVert, contentDescription = description)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        action()
                    },
                )
            }
        }
    }
}

/**
 * Escolha da pasta de destino. [currentId] é onde o item está hoje e [blockedIds] são destinos
 * impossíveis (a própria pasta e o que há dentro dela, ao mover uma pasta).
 */
@Composable
fun VaultFolderPickerDialog(
    title: String,
    tree: VaultTree,
    currentId: String?,
    blockedIds: Set<String>,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                PickerRow(VAULT_ROOT_LABEL, depth = 0, isCurrent = currentId == null, enabled = currentId != null) { onPick(null) }
                tree.flattened().forEach { (folder, depth) ->
                    val isCurrent = folder.id == currentId
                    PickerRow(folder.name, depth, isCurrent, enabled = !isCurrent && folder.id !in blockedIds) { onPick(folder.id) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun PickerRow(name: String, depth: Int, isCurrent: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = (depth * 16).dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Default.Folder, contentDescription = null, tint = color)
        Text(
            text = if (isCurrent) "$name (atual)" else name,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Pastas em ordem de exibição (cada uma seguida das que contém), com o nível de cada uma a partir de 1. */
fun VaultTree.flattened(): List<Pair<VaultFolder, Int>> {
    val result = ArrayList<Pair<VaultFolder, Int>>()
    fun visit(parentId: String?, depth: Int) {
        children(parentId).forEach { folder ->
            result += folder to depth
            visit(folder.id, depth + 1)
        }
    }
    visit(null, 1)
    return result
}

fun vaultCountLabel(count: Int, one: String, many: String): String = if (count == 1) "1 $one" else "$count $many"
