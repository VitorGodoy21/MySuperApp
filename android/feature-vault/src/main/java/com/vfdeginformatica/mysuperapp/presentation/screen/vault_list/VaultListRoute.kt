package com.vfdeginformatica.mysuperapp.presentation.screen.vault_list

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntryType
import com.vfdeginformatica.mysuperapp.domain.model.VaultStatus
import com.vfdeginformatica.mysuperapp.presentation.common.VaultSecureWindow
import com.vfdeginformatica.mysuperapp.presentation.common.findFragmentActivity
import com.vfdeginformatica.mysuperapp.presentation.components.toolbar.AppScaffold
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListEvent
import kotlinx.coroutines.launch

@Composable
fun VaultListRoute(
    onNavigateUp: () -> Unit,
    onOpenFile: (String) -> Unit,
    onOpenNote: (String?) -> Unit,
    onOpenPasswords: () -> Unit,
    onOpenBackup: () -> Unit,
    viewModel: VaultListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackBarHost = remember { SnackbarHostState() }
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }

    VaultSecureWindow()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(VaultListEvent.Refresh) }

    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is VaultListEffect.ShowMessage -> launch { snackBarHost.showSnackbar(effect.message) }
            }
        }
    }
    LaunchedEffect(state.status) {
        if (state.status == VaultStatus.Locked && viewModel.consumeAutoPrompt()) {
            viewModel.onEvent(VaultListEvent.Unlock(activity))
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.onEvent(VaultListEvent.FilesPicked(uris.map { it.toString() }))
    }

    AppScaffold(
        title = "Cofre",
        canNavigateUp = true,
        onNavigateUp = onNavigateUp,
        snackBarHostState = snackBarHost,
        toolbarActions = {
            if (state.isUnlocked) {
                IconButton(onClick = { onOpenNote(null) }) {
                    Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = "Nova nota")
                }
                IconButton(
                    onClick = {
                        viewModel.onEvent(VaultListEvent.PickerOpened)
                        picker.launch(arrayOf("*/*"))
                    },
                    enabled = state.importProgress == null,
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = "Guardar arquivo")
                }
                IconButton(onClick = { viewModel.onEvent(VaultListEvent.Lock) }) {
                    Icon(Icons.Default.Lock, contentDescription = "Bloquear cofre")
                }
            }
        },
    ) { padding ->
        VaultListScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onCreate = { viewModel.onEvent(VaultListEvent.Create(activity)) },
            onUnlock = { viewModel.onEvent(VaultListEvent.Unlock(activity)) },
            onOpenSecuritySettings = {
                runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
            },
            onOpenEntry = { entry ->
                if (entry.type == VaultEntryType.NOTE) onOpenNote(entry.id) else onOpenFile(entry.id)
            },
            onOpenPasswords = onOpenPasswords,
            onOpenBackup = onOpenBackup,
            modifier = Modifier.padding(padding),
        )
    }
}
