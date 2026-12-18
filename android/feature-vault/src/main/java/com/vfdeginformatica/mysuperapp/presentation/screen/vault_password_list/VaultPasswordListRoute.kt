package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vfdeginformatica.mysuperapp.presentation.common.VaultSecureWindow
import com.vfdeginformatica.mysuperapp.presentation.components.toolbar.AppScaffold
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultPasswordListEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultPasswordListEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultSyncBadge
import kotlinx.coroutines.launch

@Composable
fun VaultPasswordListRoute(
    onNavigateUp: () -> Unit,
    onOpen: (String?) -> Unit,
    onOpenSync: () -> Unit,
    viewModel: VaultPasswordListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackBarHost = remember { SnackbarHostState() }

    VaultSecureWindow()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(VaultPasswordListEvent.Refresh) }
    LaunchedEffect(state.isClosed) { if (state.isClosed) onNavigateUp() }
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is VaultPasswordListEffect.ShowMessage -> launch { snackBarHost.showSnackbar(effect.message) }
            }
        }
    }

    AppScaffold(
        title = "Senhas",
        canNavigateUp = true,
        onNavigateUp = onNavigateUp,
        snackBarHostState = snackBarHost,
        floatingActionButtonOnClick = { onOpen(null) },
        floatingActionButtonIcon = Icons.Default.Add,
        floatingActionButtonLabel = "Adicionar",
        toolbarActions = {
            IconButton(onClick = onOpenSync) {
                when (state.sync) {
                    VaultSyncBadge.OFF -> Icon(Icons.Default.CloudOff, contentDescription = "Backup na nuvem desativado")
                    VaultSyncBadge.SYNCED -> Icon(Icons.Default.CloudDone, contentDescription = "Backup na nuvem em dia")
                    VaultSyncBadge.PENDING -> Icon(Icons.Default.CloudUpload, contentDescription = "Alterações ainda não enviadas")
                    VaultSyncBadge.SYNCING -> Icon(Icons.Default.CloudSync, contentDescription = "Sincronizando")
                    VaultSyncBadge.FAILED -> Icon(Icons.Default.SyncProblem, contentDescription = "Falha ao sincronizar")
                }
            }
        },
    ) { padding ->
        VaultPasswordListScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onOpen = { onOpen(it) },
            modifier = Modifier.padding(padding),
        )
    }
}
