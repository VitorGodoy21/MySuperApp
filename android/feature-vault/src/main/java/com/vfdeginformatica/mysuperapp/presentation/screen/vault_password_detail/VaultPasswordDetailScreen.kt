package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordGenerator
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordOptions
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract.VaultPasswordDetailEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract.VaultPasswordDetailUiState
import kotlin.math.roundToInt

@Composable
fun VaultPasswordDetailScreen(
    state: VaultPasswordDetailUiState,
    onEvent: (VaultPasswordDetailEvent) -> Unit,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.showDiscardConfirmation) {
        AlertDialog(
            onDismissRequest = { onEvent(VaultPasswordDetailEvent.DiscardDismissed) },
            title = { Text("Descartar alterações?") },
            text = { Text("O que você alterou e ainda não salvou será perdido.") },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultPasswordDetailEvent.DiscardConfirmed) }) { Text("Descartar") }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(VaultPasswordDetailEvent.DiscardDismissed) }) { Text("Continuar editando") }
            },
        )
    }
    if (state.showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { onEvent(VaultPasswordDetailEvent.DeleteDismissed) },
            title = { Text("Excluir a senha?") },
            text = { Text("A senha será apagada do cofre e, com o backup ativado, também da nuvem. Não é possível desfazer.") },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultPasswordDetailEvent.DeleteConfirmed) }) {
                    Text("Excluir", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { onEvent(VaultPasswordDetailEvent.DeleteDismissed) }) { Text("Cancelar") } },
        )
    }
    state.generator?.let { GeneratorDialog(it, state.generated, onEvent) }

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
                    "Há alterações não salvas nesta senha. Desbloqueie o cofre para continuar e salvar.",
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
            else -> Form(state, onEvent)
        }
    }
}

@Composable
private fun Form(state: VaultPasswordDetailUiState, onEvent: (VaultPasswordDetailEvent) -> Unit) {
    val form = state.form
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = form.title,
            onValueChange = { onEvent(VaultPasswordDetailEvent.TitleChanged(it)) },
            label = { Text("Título") },
            placeholder = { Text("Ex.: Banco, Netflix") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.username,
            onValueChange = { onEvent(VaultPasswordDetailEvent.UsernameChanged(it)) },
            label = { Text("Usuário ou e-mail") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
            trailingIcon = {
                IconButton(
                    onClick = { onEvent(VaultPasswordDetailEvent.CopyUsername) },
                    enabled = form.username.isNotEmpty(),
                ) { Icon(Icons.Default.ContentCopy, contentDescription = "Copiar usuário") }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.password,
            onValueChange = { onEvent(VaultPasswordDetailEvent.PasswordChanged(it)) },
            label = { Text("Senha") },
            singleLine = true,
            visualTransformation = if (state.isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            trailingIcon = {
                Row {
                    IconButton(onClick = { onEvent(VaultPasswordDetailEvent.VisibilityToggled) }) {
                        Icon(
                            imageVector = if (state.isPasswordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (state.isPasswordVisible) "Ocultar senha" else "Mostrar senha",
                        )
                    }
                    IconButton(
                        onClick = { onEvent(VaultPasswordDetailEvent.CopyPassword) },
                        enabled = form.password.isNotEmpty(),
                    ) { Icon(Icons.Default.ContentCopy, contentDescription = "Copiar senha") }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { onEvent(VaultPasswordDetailEvent.GeneratorOpened) }) {
            Icon(Icons.Default.AutoFixHigh, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Gerar senha forte")
        }
        OutlinedTextField(
            value = form.url,
            onValueChange = { onEvent(VaultPasswordDetailEvent.UrlChanged(it)) },
            label = { Text("Site ou app") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.notes,
            onValueChange = { onEvent(VaultPasswordDetailEvent.NotesChanged(it)) },
            label = { Text("Observações") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Favorita", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = form.isFavorite, onCheckedChange = { onEvent(VaultPasswordDetailEvent.FavoriteToggled) })
        }
        Text(
            "Ao copiar, o app tenta limpar a área de transferência depois de 30 segundos. " +
                "O Android só permite isso com o app aberto, então a limpeza pode acontecer quando você voltar ao cofre.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { onEvent(VaultPasswordDetailEvent.Save) },
            enabled = state.canSave,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.isSaving) "Salvando…" else "Salvar") }
    }
}

@Composable
private fun GeneratorDialog(
    options: VaultPasswordOptions,
    generated: String,
    onEvent: (VaultPasswordDetailEvent) -> Unit,
) {
    AlertDialog(
        onDismissRequest = { onEvent(VaultPasswordDetailEvent.GeneratorDismissed) },
        title = { Text("Gerar senha") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SelectionContainer {
                    Text(
                        text = generated.ifEmpty { "Escolha ao menos um tipo de caractere" },
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Tamanho: ${options.length}", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = options.length.toFloat(),
                    onValueChange = { onEvent(VaultPasswordDetailEvent.GeneratorChanged(options.copy(length = it.roundToInt()))) },
                    valueRange = VaultPasswordGenerator.MIN_LENGTH.toFloat()..VaultPasswordGenerator.MAX_LENGTH.toFloat(),
                )
                GeneratorOption("Letras minúsculas", options.lowercase) {
                    onEvent(VaultPasswordDetailEvent.GeneratorChanged(options.copy(lowercase = it)))
                }
                GeneratorOption("Letras maiúsculas", options.uppercase) {
                    onEvent(VaultPasswordDetailEvent.GeneratorChanged(options.copy(uppercase = it)))
                }
                GeneratorOption("Números", options.digits) {
                    onEvent(VaultPasswordDetailEvent.GeneratorChanged(options.copy(digits = it)))
                }
                GeneratorOption("Símbolos", options.symbols) {
                    onEvent(VaultPasswordDetailEvent.GeneratorChanged(options.copy(symbols = it)))
                }
                TextButton(
                    onClick = { onEvent(VaultPasswordDetailEvent.GeneratorRegenerate) },
                    enabled = options.isValid,
                ) { Text("Gerar outra") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onEvent(VaultPasswordDetailEvent.GeneratorAccepted) }, enabled = generated.isNotEmpty()) {
                Text("Usar esta senha")
            }
        },
        dismissButton = { TextButton(onClick = { onEvent(VaultPasswordDetailEvent.GeneratorDismissed) }) { Text("Cancelar") } },
    )
}

@Composable
private fun GeneratorOption(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
