package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.VaultSyncStatus
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract.VaultPasswordSyncEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract.VaultPasswordSyncUiState

@Composable
fun VaultPasswordSyncScreen(
    state: VaultPasswordSyncUiState,
    onEvent: (VaultPasswordSyncEvent) -> Unit,
    onRevealKey: () -> Unit,
    onOpenFiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    state.newKey?.let { NewKeyDialog(it, state, onEvent) }
    state.keyInput?.let { ConnectDialog(it, state.isWorking, onEvent) }
    state.disableWithRemote?.let { deleteRemote ->
        AlertDialog(
            onDismissRequest = { onEvent(VaultPasswordSyncEvent.DisableDismissed) },
            title = { Text(if (deleteRemote) "Apagar o backup da nuvem?" else "Desativar neste aparelho?") },
            text = {
                Text(
                    if (deleteRemote) {
                        "Tudo o que está na nuvem será apagado: as senhas e os arquivos e notas enviados. " +
                            "O backup será desativado neste aparelho. O que está guardado aqui continua aqui. " +
                            "Itens que só existem na nuvem serão perdidos. Outros aparelhos deixam de sincronizar."
                    } else {
                        "Senhas, arquivos e notas continuam neste aparelho e o backup permanece na nuvem. " +
                            "Para reconectar depois você vai precisar da chave de recuperação."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultPasswordSyncEvent.DisableConfirmed) }) {
                    Text(if (deleteRemote) "Apagar backup" else "Desativar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { onEvent(VaultPasswordSyncEvent.DisableDismissed) }) { Text("Cancelar") } },
        )
    }

    Box(modifier.fillMaxSize()) {
        val status = state.status
        when {
            state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            status == null -> Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(state.error ?: "Não foi possível carregar o estado do backup", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { onEvent(VaultPasswordSyncEvent.Refresh) }) { Text("Tentar novamente") }
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.isWorking) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    "O backup é cifrado neste aparelho antes do envio. O servidor guarda apenas conteúdo cifrado " +
                        "e nunca recebe a chave. Uma única chave de recuperação abre tudo em outro aparelho.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (status.isEnabled) {
                    Enabled(state, status, onEvent, onRevealKey, onOpenFiles)
                } else {
                    Scope(
                        title = "Senhas",
                        rule = "Todas, automaticamente",
                        body = "Com o backup ativado, todas as senhas vão para a nuvem sem você precisar escolher.",
                    )
                    Scope(
                        title = "Arquivos e notas",
                        rule = "Somente os que você escolher",
                        body = "Nenhum arquivo ou nota é enviado sozinho. Você escolhe item por item depois de ativar.",
                    )
                    Disabled(status.hasRemoteBackup, state.isWorking, onEvent)
                }
            }
        }
    }
}

@Composable
private fun Disabled(hasRemoteBackup: Boolean?, isWorking: Boolean, onEvent: (VaultPasswordSyncEvent) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Backup desativado neste aparelho", style = MaterialTheme.typography.titleMedium)
            when (hasRemoteBackup) {
                null -> {
                    Text("Não foi possível consultar o servidor. Verifique a conexão e tente novamente.")
                    OutlinedButton(onClick = { onEvent(VaultPasswordSyncEvent.Refresh) }) { Text("Tentar novamente") }
                }
                true -> {
                    Text("Esta conta já tem um backup. Informe a chave de recuperação para trazer as senhas e poder baixar os arquivos e notas enviados.")
                    Button(onClick = { onEvent(VaultPasswordSyncEvent.ConnectRequested) }, enabled = !isWorking) {
                        Text("Conectar com a chave de recuperação")
                    }
                    Text(
                        "Perdeu a chave? O backup atual não pode ser aberto. Você pode apagá-lo e ativar um novo; o que só existe na nuvem será perdido.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { onEvent(VaultPasswordSyncEvent.DisableRequested(deleteRemote = true)) }, enabled = !isWorking) {
                        Text("Apagar o backup da nuvem", color = MaterialTheme.colorScheme.error)
                    }
                }
                false -> {
                    Text(
                        "Ao ativar, o app gera uma chave de recuperação. Só ela abre o backup em outro aparelho: " +
                            "sem a chave e sem este aparelho, nada do backup pode ser recuperado.",
                    )
                    Button(onClick = { onEvent(VaultPasswordSyncEvent.EnableRequested) }, enabled = !isWorking) {
                        Text("Ativar backup na nuvem")
                    }
                }
            }
        }
    }
}

/** Bloco que deixa explícito o que entra no backup para cada tipo de conteúdo. */
@Composable
private fun Scope(
    title: String,
    rule: String,
    body: String,
    content: @Composable () -> Unit = {},
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = rule.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(body, style = MaterialTheme.typography.bodyMedium)
            content()
        }
    }
}

@Composable
private fun Enabled(
    state: VaultPasswordSyncUiState,
    status: VaultSyncStatus,
    onEvent: (VaultPasswordSyncEvent) -> Unit,
    onRevealKey: () -> Unit,
    onOpenFiles: () -> Unit,
) {
    Scope(
        title = "Senhas",
        rule = "Todas, automaticamente",
        body = "Todas as senhas deste aparelho (${status.passwordCount}) entram no backup, sem você precisar escolher. " +
            "O envio acontece ao abrir a tela de Senhas ou em Sincronizar agora.",
    ) {
        Text(
            text = if (status.hasPendingChanges) "Há alterações neste aparelho que ainda não foram enviadas."
            else "Em dia desde a última sincronização.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { onEvent(VaultPasswordSyncEvent.SyncNow) }, enabled = !state.isWorking) {
            Text("Sincronizar agora")
        }
    }
    Scope(
        title = "Arquivos e notas",
        rule = "Somente os que você escolher",
        body = "Nada é enviado sozinho. Um arquivo ou nota só vai para a nuvem quando você o escolhe, " +
            "e fica lá até você remover.",
    ) {
        Text(
            text = when (val cloud = status.cloudItemCount) {
                null -> "${status.localItemCount} neste aparelho. Não foi possível consultar a nuvem agora."
                else -> "$cloud na nuvem • ${status.localItemCount} neste aparelho."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onOpenFiles, enabled = !state.isWorking) { Text("Escolher arquivos e notas") }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Chave de recuperação", style = MaterialTheme.typography.titleMedium)
            val key = state.revealedKey
            if (key == null) {
                Text("A mesma chave abre as senhas e os arquivos em outro aparelho. Exibi-la pede a confirmação da sua identidade.")
                OutlinedButton(onClick = onRevealKey, enabled = !state.isWorking) { Text("Ver chave de recuperação") }
            } else {
                KeyText(key)
                OutlinedButton(onClick = { onEvent(VaultPasswordSyncEvent.HideKey) }) { Text("Ocultar") }
            }
        }
    }
    TextButton(onClick = { onEvent(VaultPasswordSyncEvent.DisableRequested(deleteRemote = false)) }, enabled = !state.isWorking) {
        Text("Desativar neste aparelho")
    }
    TextButton(onClick = { onEvent(VaultPasswordSyncEvent.DisableRequested(deleteRemote = true)) }, enabled = !state.isWorking) {
        Text("Apagar o backup da nuvem", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun KeyText(key: String) {
    SelectionContainer {
        Text(key, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun NewKeyDialog(key: String, state: VaultPasswordSyncUiState, onEvent: (VaultPasswordSyncEvent) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Anote a chave de recuperação") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Guarde esta chave fora do aparelho, em lugar seguro. Ela não é enviada ao servidor e " +
                        "ninguém consegue recuperá-la para você. Capturas de tela estão bloqueadas.",
                )
                KeyText(key)
                Text("Para confirmar que anotou, digite o último grupo da chave.")
                OutlinedTextField(
                    value = state.confirmation,
                    onValueChange = { onEvent(VaultPasswordSyncEvent.ConfirmationChanged(it)) },
                    label = { Text("Último grupo") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onEvent(VaultPasswordSyncEvent.EnableConfirmed) }, enabled = state.canConfirmNewKey) {
                Text(if (state.isWorking) "Ativando…" else "Ativar backup")
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(VaultPasswordSyncEvent.EnableCancelled) }, enabled = !state.isWorking) { Text("Cancelar") }
        },
    )
}

@Composable
private fun ConnectDialog(input: String, isWorking: Boolean, onEvent: (VaultPasswordSyncEvent) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Conectar ao backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Digite a chave de recuperação anotada quando o backup foi ativado. As senhas deste aparelho serão mescladas às do backup.")
                OutlinedTextField(
                    value = input,
                    onValueChange = { onEvent(VaultPasswordSyncEvent.KeyInputChanged(it)) },
                    label = { Text("Chave de recuperação") },
                    minLines = 2,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onEvent(VaultPasswordSyncEvent.ConnectConfirmed) }, enabled = input.isNotBlank() && !isWorking) {
                Text(if (isWorking) "Conectando…" else "Conectar")
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(VaultPasswordSyncEvent.ConnectCancelled) }, enabled = !isWorking) { Text("Cancelar") }
        },
    )
}
