package com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultPreview
import com.vfdeginformatica.mysuperapp.domain.model.VaultTree
import com.vfdeginformatica.mysuperapp.presentation.common.VaultFolderPickerDialog
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSeekableContent
import com.vfdeginformatica.mysuperapp.presentation.common.VaultImage
import com.vfdeginformatica.mysuperapp.presentation.common.VaultPdfPages
import com.vfdeginformatica.mysuperapp.presentation.common.VaultVideoPlayer
import com.vfdeginformatica.mysuperapp.presentation.common.formatVaultDate
import com.vfdeginformatica.mysuperapp.presentation.common.formatVaultSize
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract.VaultFileViewEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract.VaultFileViewUiState

@Composable
fun VaultFileViewScreen(
    state: VaultFileViewUiState,
    onEvent: (VaultFileViewEvent) -> Unit,
    openVideo: () -> VaultSeekableContent,
    modifier: Modifier = Modifier,
) {
    state.renameDraft?.let { draft ->
        AlertDialog(
            onDismissRequest = { onEvent(VaultFileViewEvent.RenameDismissed) },
            title = { Text("Renomear") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { onEvent(VaultFileViewEvent.RenameChanged(it)) },
                    label = { Text("Nome") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultFileViewEvent.RenameConfirmed) }, enabled = draft.isNotBlank()) {
                    Text("Salvar")
                }
            },
            dismissButton = { TextButton(onClick = { onEvent(VaultFileViewEvent.RenameDismissed) }) { Text("Cancelar") } },
        )
    }
    if (state.showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { onEvent(VaultFileViewEvent.DeleteDismissed) },
            title = { Text("Excluir do cofre?") },
            text = { Text("O arquivo será apagado do cofre e não poderá ser recuperado.") },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultFileViewEvent.DeleteConfirmed) }) {
                    Text("Excluir", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { onEvent(VaultFileViewEvent.DeleteDismissed) }) { Text("Cancelar") } },
        )
    }

    state.moveFolders?.let { folders ->
        VaultFolderPickerDialog(
            title = "Mover para",
            tree = VaultTree(folders),
            currentId = state.entry?.folderId,
            blockedIds = emptySet(),
            onPick = { onEvent(VaultFileViewEvent.MoveTargetPicked(it)) },
            onDismiss = { onEvent(VaultFileViewEvent.MoveDismissed) },
        )
    }

    Column(modifier.fillMaxSize()) {
        if (state.isWorking) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.entry?.let { EntryHeader(it) }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val preview = state.preview
            when {
                state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.error != null -> Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { onEvent(VaultFileViewEvent.Reload) }) { Text("Tentar novamente") }
                }
                preview is VaultPreview.Image -> VaultImage(
                    preview.bytes,
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                )
                preview is VaultPreview.Text -> SelectionContainer {
                    Text(
                        preview.text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                    )
                }
                preview is VaultPreview.Pdf -> VaultPdfPages(preview.path, Modifier.fillMaxSize())
                preview is VaultPreview.Video ->
                    VaultVideoPlayer(state.entry?.name.orEmpty(), openVideo, Modifier.fillMaxSize())
                preview is VaultPreview.Unavailable -> Text(
                    text = preview.reason
                        ?: "Este tipo de arquivo não tem visualização no app. Use Exportar para salvar uma cópia fora do cofre.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
            }
        }
    }
}

@Composable
private fun EntryHeader(entry: VaultEntry) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            text = "${formatVaultSize(entry.size)} • guardado em ${formatVaultDate(entry.createdAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
