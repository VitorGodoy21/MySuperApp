package com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.domain.model.VaultTree
import com.vfdeginformatica.mysuperapp.presentation.common.VaultFolderPickerDialog
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailUiState

@Composable
fun VaultNoteDetailScreen(
    state: VaultNoteDetailUiState,
    onEvent: (VaultNoteDetailEvent) -> Unit,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.showDiscardConfirmation) {
        AlertDialog(
            onDismissRequest = { onEvent(VaultNoteDetailEvent.DiscardDismissed) },
            title = { Text("Descartar alterações?") },
            text = { Text("O que você digitou e ainda não salvou será perdido.") },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultNoteDetailEvent.DiscardConfirmed) }) { Text("Descartar") }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(VaultNoteDetailEvent.DiscardDismissed) }) { Text("Continuar editando") }
            },
        )
    }
    if (state.showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { onEvent(VaultNoteDetailEvent.DeleteDismissed) },
            title = { Text("Excluir a nota?") },
            text = { Text("A nota será apagada do cofre e não poderá ser recuperada.") },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultNoteDetailEvent.DeleteConfirmed) }) {
                    Text("Excluir", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { onEvent(VaultNoteDetailEvent.DeleteDismissed) }) { Text("Cancelar") } },
        )
    }
    // Com o cofre bloqueado os nomes das pastas também saem da tela.
    state.moveFolders?.takeUnless { state.isLocked }?.let { folders ->
        VaultFolderPickerDialog(
            title = "Mover para",
            tree = VaultTree(folders),
            currentId = state.folderId,
            blockedIds = emptySet(),
            onPick = { onEvent(VaultNoteDetailEvent.MoveTargetPicked(it)) },
            onDismiss = { onEvent(VaultNoteDetailEvent.MoveDismissed) },
        )
    }

    Box(modifier.fillMaxSize()) {
        when {
            state.isLocked -> Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text("Cofre bloqueado", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Sua nota tem alterações não salvas. Desbloqueie o cofre para continuar e salvar.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = onUnlock, enabled = !state.isAuthenticating) { Text("Desbloquear") }
            }
            state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            state.error != null -> Text(
                state.error,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
            )
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = state.title,
                    onValueChange = { onEvent(VaultNoteDetailEvent.TitleChanged(it)) },
                    label = { Text("Título") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.text,
                    onValueChange = { onEvent(VaultNoteDetailEvent.TextChanged(it)) },
                    label = { Text("Nota") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
                Button(
                    onClick = { onEvent(VaultNoteDetailEvent.Save) },
                    enabled = state.canSave,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (state.isSaving) "Salvando…" else "Salvar") }
            }
        }
    }
}
