package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vfdeginformatica.mysuperapp.presentation.common.VaultClipboard
import com.vfdeginformatica.mysuperapp.presentation.common.VaultSecureWindow
import com.vfdeginformatica.mysuperapp.presentation.common.findFragmentActivity
import com.vfdeginformatica.mysuperapp.presentation.components.toolbar.AppScaffold
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract.VaultPasswordDetailEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract.VaultPasswordDetailEvent
import kotlinx.coroutines.launch

@Composable
fun VaultPasswordDetailRoute(
    onNavigateUp: () -> Unit,
    viewModel: VaultPasswordDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackBarHost = remember { SnackbarHostState() }
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }

    VaultSecureWindow()
    BackHandler { viewModel.onEvent(VaultPasswordDetailEvent.Back) }
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                VaultPasswordDetailEffect.NavigateUp -> onNavigateUp()
                is VaultPasswordDetailEffect.ShowMessage -> launch { snackBarHost.showSnackbar(effect.message) }
                is VaultPasswordDetailEffect.Copy -> {
                    VaultClipboard.copy(context, effect.text)
                    launch { snackBarHost.showSnackbar(effect.message) }
                }
            }
        }
    }

    AppScaffold(
        title = if (state.isNew) "Nova senha" else "Senha",
        canNavigateUp = true,
        onNavigateUp = { viewModel.onEvent(VaultPasswordDetailEvent.Back) },
        snackBarHostState = snackBarHost,
        toolbarActions = {
            if (!state.isNew && !state.isLocked) {
                IconButton(
                    onClick = { viewModel.onEvent(VaultPasswordDetailEvent.DeleteRequested) },
                    enabled = !state.isSaving,
                ) { Icon(Icons.Default.Delete, contentDescription = "Excluir senha") }
            }
        },
    ) { padding ->
        VaultPasswordDetailScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onUnlock = { viewModel.onEvent(VaultPasswordDetailEvent.Unlock(activity)) },
            modifier = Modifier.padding(padding),
        )
    }
}
