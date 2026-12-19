package com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntryType
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupItem
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupState
import com.vfdeginformatica.mysuperapp.presentation.common.VaultBreadcrumb
import com.vfdeginformatica.mysuperapp.presentation.common.VaultFolderRow
import com.vfdeginformatica.mysuperapp.presentation.common.formatVaultSize
import com.vfdeginformatica.mysuperapp.presentation.common.vaultCountLabel
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultTransfer

@Composable
fun VaultBackupFilesScreen(
    state: VaultBackupFilesUiState,
    onEvent: (VaultBackupFilesEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    state.pendingRemoval?.let { item ->
        val cloudOnly = item.state == VaultBackupState.CLOUD_ONLY
        AlertDialog(
            onDismissRequest = { onEvent(VaultBackupFilesEvent.RemoveDismissed) },
            title = { Text(if (cloudOnly) "Apagar da nuvem?" else "Remover da nuvem?") },
            text = {
                Text(
                    if (cloudOnly) {
                        "\"${item.entry.name}\" existe somente na nuvem. Ao apagar, ele é perdido e não pode ser recuperado."
                    } else {
                        "\"${item.entry.name}\" sai do backup e continua guardado neste aparelho."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultBackupFilesEvent.RemoveConfirmed) }) {
                    Text(if (cloudOnly) "Apagar" else "Remover", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { onEvent(VaultBackupFilesEvent.RemoveDismissed) }) { Text("Cancelar") } },
        )
    }
    state.pendingBatch?.let { batch ->
        val where = batch.folderName?.let { "da pasta \"$it\" e das subpastas" } ?: "do cofre inteiro"
        val count = vaultCountLabel(batch.entries.size, "item", "itens")
        AlertDialog(
            onDismissRequest = { onEvent(VaultBackupFilesEvent.BatchDismissed) },
            title = { Text(if (batch.isDownload) "Baixar da nuvem?" else "Enviar para a nuvem?") },
            text = {
                Text(
                    if (batch.isDownload) {
                        "$count $where (${formatVaultSize(batch.bytes)}) que só existem na nuvem serão baixados para este aparelho."
                    } else {
                        "$count $where (${formatVaultSize(batch.bytes)}) serão enviados agora. " +
                            "O que você guardar nesta pasta depois não é enviado sozinho."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultBackupFilesEvent.BatchConfirmed) }) {
                    Text(if (batch.isDownload) "Baixar" else "Enviar")
                }
            },
            dismissButton = { TextButton(onClick = { onEvent(VaultBackupFilesEvent.BatchDismissed) }) { Text("Cancelar") } },
        )
    }

    Box(modifier.fillMaxSize()) {
        when {
            state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            state.error != null && state.items.isEmpty() -> Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(state.error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { onEvent(VaultBackupFilesEvent.Refresh) }) { Text("Tentar novamente") }
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "intro") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Só os itens que você enviar daqui vão para a nuvem. Os demais ficam apenas neste aparelho.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "${state.inCloudCount} na nuvem • ${state.onDeviceCount} neste aparelho",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                state.transfer?.let { transfer ->
                    item(key = "transfer") { TransferCard(transfer) { onEvent(VaultBackupFilesEvent.CancelTransfer) } }
                }
                item(key = "path") { VaultBreadcrumb(state.path, { onEvent(VaultBackupFilesEvent.OpenFolder(it)) }) }
                item(key = "folder-actions") { FolderActions(state, onEvent) }
                val folders = state.visibleFolders
                if (folders.isNotEmpty()) {
                    item(key = "folders-title") { SectionTitle("Pastas") }
                    items(folders, key = { "folder:" + it.id }) { folder ->
                        val summary = state.summary(folder.id)
                        VaultFolderRow(
                            name = folder.name,
                            summary = if (summary.total == 0) "Vazia" else "${summary.inCloud} de ${summary.total} na nuvem",
                            onOpen = { onEvent(VaultBackupFilesEvent.OpenFolder(folder.id)) },
                            actionsEnabled = !state.isBusy,
                            actions = listOfNotNull(
                                ("Enviar pasta (${summary.toSend})" to { onEvent(VaultBackupFilesEvent.SendFolderRequested(folder.id)) })
                                    .takeIf { summary.toSend > 0 },
                                ("Baixar pasta (${summary.toDownload})" to { onEvent(VaultBackupFilesEvent.DownloadFolderRequested(folder.id)) })
                                    .takeIf { summary.toDownload > 0 },
                            ),
                        )
                    }
                }
                item(key = "device-title") { SectionTitle("Neste aparelho") }
                if (state.onDevice.isEmpty()) {
                    item(key = "device-empty") {
                        EmptyText(
                            when {
                                state.currentFolderId != null -> "Esta pasta não tem arquivos nem notas neste aparelho."
                                folders.isNotEmpty() -> "Não há arquivos nem notas fora das pastas."
                                else -> "O cofre deste aparelho não tem arquivos nem notas."
                            },
                        )
                    }
                }
                items(state.onDevice, key = { "device:" + it.entry.id }) { item -> ItemCard(item, state.isBusy, onEvent) }
                if (state.cloudOnly.isNotEmpty()) {
                    item(key = "cloud-title") { SectionTitle("Somente na nuvem") }
                    items(state.cloudOnly, key = { "cloud:" + it.entry.id }) { item -> ItemCard(item, state.isBusy, onEvent) }
                }
            }
        }
    }
}

/** Ações sobre tudo o que há na pasta aberta e nas subpastas (na raiz, o cofre inteiro). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderActions(state: VaultBackupFilesUiState, onEvent: (VaultBackupFilesEvent) -> Unit) {
    val folderId = state.currentFolderId
    val summary = state.summary(folderId)
    if (summary.toSend == 0 && summary.toDownload == 0) return
    val scope = if (folderId == null) "tudo" else "esta pasta"
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (summary.toSend > 0) {
            OutlinedButton(onClick = { onEvent(VaultBackupFilesEvent.SendFolderRequested(folderId)) }, enabled = !state.isBusy) {
                Text("Enviar $scope (${summary.toSend})")
            }
        }
        if (summary.toDownload > 0) {
            OutlinedButton(onClick = { onEvent(VaultBackupFilesEvent.DownloadFolderRequested(folderId)) }, enabled = !state.isBusy) {
                Text("Baixar $scope (${summary.toDownload})")
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun EmptyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TransferCard(transfer: VaultTransfer, onCancel: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val action = if (transfer.isDownload) "Baixando da nuvem" else "Enviando para a nuvem"
            Text(
                if (transfer.count > 1) "$action: ${transfer.index} de ${transfer.count}" else action,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(transfer.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            if (transfer.total > 0) {
                LinearProgressIndicator(
                    progress = { (transfer.bytes.toFloat() / transfer.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Text(
                "Mantenha o app aberto e o cofre desbloqueado até terminar.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onCancel) { Text("Cancelar") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemCard(item: VaultBackupItem, isBusy: Boolean, onEvent: (VaultBackupFilesEvent) -> Unit) {
    val entry = item.entry
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    imageVector = if (entry.type == VaultEntryType.NOTE) Icons.AutoMirrored.Filled.StickyNote2
                    else Icons.AutoMirrored.Filled.InsertDriveFile,
                    contentDescription = if (entry.type == VaultEntryType.NOTE) "Nota" else "Arquivo",
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(Modifier.weight(1f)) {
                    Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = formatVaultSize(entry.size) + " • " + when (item.state) {
                            VaultBackupState.LOCAL_ONLY -> "Só neste aparelho"
                            VaultBackupState.BACKED_UP -> "Na nuvem"
                            VaultBackupState.OUTDATED -> "Na nuvem, versão ou pasta anterior"
                            VaultBackupState.CLOUD_NEWER -> "Na nuvem há uma versão mais nova"
                            VaultBackupState.CLOUD_ONLY -> "Só na nuvem"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (item.state) {
                    VaultBackupState.LOCAL_ONLY ->
                        Button(onClick = { onEvent(VaultBackupFilesEvent.Send(entry.id)) }, enabled = !isBusy) { Text("Enviar para a nuvem") }
                    VaultBackupState.OUTDATED ->
                        Button(onClick = { onEvent(VaultBackupFilesEvent.Send(entry.id)) }, enabled = !isBusy) { Text("Atualizar na nuvem") }
                    VaultBackupState.CLOUD_ONLY ->
                        Button(onClick = { onEvent(VaultBackupFilesEvent.Download(entry.id)) }, enabled = !isBusy) { Text("Baixar") }
                    VaultBackupState.CLOUD_NEWER ->
                        Button(onClick = { onEvent(VaultBackupFilesEvent.Download(entry.id)) }, enabled = !isBusy) {
                            Text("Baixar a versão da nuvem")
                        }
                    VaultBackupState.BACKED_UP -> Unit
                }
                if (item.state != VaultBackupState.LOCAL_ONLY) {
                    OutlinedButton(onClick = { onEvent(VaultBackupFilesEvent.RemoveRequested(entry.id)) }, enabled = !isBusy) {
                        Text(if (item.state == VaultBackupState.CLOUD_ONLY) "Apagar da nuvem" else "Remover da nuvem")
                    }
                }
            }
        }
    }
}
