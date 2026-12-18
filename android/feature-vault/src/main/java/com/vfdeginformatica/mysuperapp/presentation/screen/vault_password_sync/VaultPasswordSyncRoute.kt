package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync

import androidx.compose.foundation.layout.padding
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
import com.vfdeginformatica.mysuperapp.presentation.common.VaultSecureWindow
import com.vfdeginformatica.mysuperapp.presentation.common.findFragmentActivity
import com.vfdeginformatica.mysuperapp.presentation.components.toolbar.AppScaffold
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract.VaultPasswordSyncEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract.VaultPasswordSyncEvent
import kotlinx.coroutines.launch

@Composable
fun VaultPasswordSyncRoute(
    onNavigateUp: () -> Unit,
    onOpenFiles: () -> Unit,
    viewModel: VaultPasswordSyncViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackBarHost = remember { SnackbarHostState() }
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }

    VaultSecureWindow()
    // Ao voltar da escolha de arquivos, as contagens são atualizadas.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(VaultPasswordSyncEvent.Refresh) }
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                VaultPasswordSyncEffect.NavigateUp -> onNavigateUp()
                is VaultPasswordSyncEffect.ShowMessage -> launch { snackBarHost.showSnackbar(effect.message) }
            }
        }
    }

    AppScaffold(
        title = "Backup na nuvem",
        canNavigateUp = true,
        onNavigateUp = onNavigateUp,
        snackBarHostState = snackBarHost,
    ) { padding ->
        VaultPasswordSyncScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onRevealKey = { viewModel.onEvent(VaultPasswordSyncEvent.RevealKey(activity)) },
            onOpenFiles = onOpenFiles,
            modifier = Modifier.padding(padding),
        )
    }
}
