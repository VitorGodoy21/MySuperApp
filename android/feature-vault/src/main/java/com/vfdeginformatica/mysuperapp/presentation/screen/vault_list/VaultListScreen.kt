package com.vfdeginformatica.mysuperapp.presentation.screen.vault_list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntryType
import com.vfdeginformatica.mysuperapp.domain.model.VaultFilter
import com.vfdeginformatica.mysuperapp.domain.model.VaultImportProgress
import com.vfdeginformatica.mysuperapp.domain.model.VaultStatus
import com.vfdeginformatica.mysuperapp.presentation.common.formatVaultDate
import com.vfdeginformatica.mysuperapp.presentation.common.formatVaultSize
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListUiState

@Composable
fun VaultListScreen(
    state: VaultListUiState,
    onEvent: (VaultListEvent) -> Unit,
    onCreate: () -> Unit,
    onUnlock: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onOpenEntry: (VaultEntry) -> Unit,
    onOpenPasswords: () -> Unit,
    onOpenBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.showWipeConfirmation) {
        AlertDialog(
            onDismissRequest = { onEvent(VaultListEvent.WipeDismissed) },
            title = { Text("Apagar o cofre?") },
            text = { Text("Todos os arquivos e notas do cofre desta conta serão apagados deste aparelho. Não é possível desfazer.") },
            confirmButton = {
                TextButton(onClick = { onEvent(VaultListEvent.WipeConfirmed) }) {
                    Text("Apagar tudo", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { onEvent(VaultListEvent.WipeDismissed) }) { Text("Cancelar") } },
        )
    }

    Box(modifier.fillMaxSize()) {
        when (state.status) {
            null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            VaultStatus.NoAccount -> VaultMessage(
                icon = Icons.Default.Lock,
                title = "Entre na sua conta",
                body = "O cofre é separado por conta. Entre para abrir o seu.",
            )
            VaultStatus.DeviceNotSecure -> VaultMessage(
                icon = Icons.Default.Warning,
                title = "Configure um bloqueio de tela",
                body = "O cofre usa o PIN, padrão, senha ou biometria do aparelho para proteger a chave de criptografia. " +
                    "Ative um bloqueio de tela para criar o cofre.",
                actionLabel = "Abrir configurações de segurança",
                onAction = onOpenSecuritySettings,
            )
            VaultStatus.NotCreated -> VaultSetup(isWorking = state.isAuthenticating, onCreate = onCreate)
            VaultStatus.Locked -> VaultMessage(
                icon = Icons.Default.Lock,
                title = "Cofre bloqueado",
                body = "Confirme a biometria ou o PIN, padrão ou senha do aparelho para abrir.",
                actionLabel = "Desbloquear",
                actionEnabled = !state.isAuthenticating,
                onAction = onUnlock,
                destructiveLabel = "Apagar cofre",
                onDestructive = { onEvent(VaultListEvent.WipeRequested) },
            )
            VaultStatus.Invalidated -> VaultMessage(
                icon = Icons.Default.Warning,
                title = "Cofre irrecuperável",
                body = "A chave deste cofre foi invalidada pelo aparelho, o que acontece quando o bloqueio de tela é " +
                    "removido. O conteúdo guardado não pode mais ser aberto. Apague o cofre para criar um novo.",
                actionLabel = "Apagar e criar novo",
                onAction = { onEvent(VaultListEvent.WipeRequested) },
            )
            VaultStatus.Unlocked -> VaultContent(state, onEvent, onOpenEntry, onOpenPasswords, onOpenBackup)
        }
    }
}

@Composable
private fun VaultMessage(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: () -> Unit = {},
    destructiveLabel: String? = null,
    onDestructive: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null) {
            Spacer(Modifier.height(24.dp))
            Button(onClick = onAction, enabled = actionEnabled) { Text(actionLabel) }
        }
        if (destructiveLabel != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onDestructive) { Text(destructiveLabel, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun VaultSetup(isWorking: Boolean, onCreate: () -> Unit) {
    var acknowledged by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Criar o cofre", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Arquivos e notas guardados aqui ficam criptografados somente neste aparelho. Nada é enviado para a nuvem.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Antes de continuar", style = MaterialTheme.typography.titleMedium)
                listOf(
                    "Não existe cópia de segurança nem recuperação. O conteúdo não aparece em outro aparelho nem em outro login.",
                    "Desinstalar o app, limpar os dados do app ou trocar de aparelho apaga o cofre para sempre.",
                    "Remover o bloqueio de tela do aparelho invalida a chave e torna o conteúdo irrecuperável.",
                    "Guardar um arquivo não apaga o original. Apague-o você mesmo se não quiser mantê-lo fora do cofre.",
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { acknowledged = !acknowledged },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = acknowledged, onCheckedChange = { acknowledged = it })
            Text("Entendi que o conteúdo do cofre não pode ser recuperado.", style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = onCreate, enabled = acknowledged && !isWorking, modifier = Modifier.fillMaxWidth()) {
            Text("Criar cofre")
        }
    }
}

@Composable
private fun VaultContent(
    state: VaultListUiState,
    onEvent: (VaultListEvent) -> Unit,
    onOpenEntry: (VaultEntry) -> Unit,
    onOpenPasswords: () -> Unit,
    onOpenBackup: () -> Unit,
) {
    val entries = state.visibleEntries
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.importProgress?.let { progress ->
            item(key = "import") { ImportCard(progress) { onEvent(VaultListEvent.ImportCancelled) } }
        }
        item(key = "passwords") {
            ShortcutCard(Icons.Default.Key, "Senhas", "Cadastro de senhas, todas incluídas no backup quando ativado", onOpenPasswords)
        }
        item(key = "backup") {
            ShortcutCard(
                Icons.Default.Cloud, "Backup na nuvem",
                "Senhas: todas. Arquivos e notas: só os que você escolher", onOpenBackup,
            )
        }
        item(key = "search") {
            OutlinedTextField(
                value = state.query,
                onValueChange = { onEvent(VaultListEvent.QueryChanged(it)) },
                label = { Text("Buscar por nome") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "filters") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(VaultFilter.ALL to "Tudo", VaultFilter.FILES to "Arquivos", VaultFilter.NOTES to "Notas")
                    .forEach { (filter, label) ->
                        FilterChip(
                            selected = state.filter == filter,
                            onClick = { onEvent(VaultListEvent.FilterChanged(filter)) },
                            label = { Text(label) },
                        )
                    }
            }
        }
        state.error?.let { error ->
            item(key = "error") {
                Column {
                    Text(error, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { onEvent(VaultListEvent.Refresh) }) { Text("Tentar novamente") }
                }
            }
        }
        if (entries.isEmpty() && state.error == null && !state.isLoading) {
            item(key = "empty") {
                Text(
                    text = if (state.entries.isEmpty()) {
                        "O cofre está vazio. Use os botões no topo para guardar um arquivo ou criar uma nota."
                    } else {
                        "Nenhum item encontrado."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
        items(entries, key = { it.id }) { entry -> EntryRow(entry) { onOpenEntry(entry) } }
        item(key = "wipe") {
            TextButton(onClick = { onEvent(VaultListEvent.WipeRequested) }, modifier = Modifier.padding(top = 16.dp)) {
                Text("Apagar cofre", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (state.isLoading && state.entries.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }
}

@Composable
private fun ShortcutCard(icon: ImageVector, title: String, description: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun ImportCard(progress: VaultImportProgress, onCancel: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Guardando ${progress.index} de ${progress.total}", style = MaterialTheme.typography.titleSmall)
            Text(progress.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            val size = progress.size
            if (size != null && size > 0) {
                LinearProgressIndicator(
                    progress = { (progress.bytes.toFloat() / size).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            TextButton(onClick = onCancel) { Text("Cancelar") }
        }
    }
}

@Composable
private fun EntryRow(entry: VaultEntry, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (entry.type == VaultEntryType.NOTE) Icons.AutoMirrored.Filled.StickyNote2
                else Icons.AutoMirrored.Filled.InsertDriveFile,
                contentDescription = if (entry.type == VaultEntryType.NOTE) "Nota" else "Arquivo",
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${formatVaultSize(entry.size)} • ${formatVaultDate(entry.updatedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun VaultListScreenPreview() {
    VaultListScreen(
        state = VaultListUiState(
            status = VaultStatus.Unlocked,
            entries = listOf(
                VaultEntry("1", VaultEntryType.FILE, "Contrato.pdf", "application/pdf", 482_113, 0, 0),
                VaultEntry("2", VaultEntryType.NOTE, "Senhas do roteador", "text/plain", 96, 0, 0),
            ),
        ),
        onEvent = {},
        onCreate = {},
        onUnlock = {},
        onOpenSecuritySettings = {},
        onOpenEntry = {},
        onOpenPasswords = {},
        onOpenBackup = {},
    )
}
