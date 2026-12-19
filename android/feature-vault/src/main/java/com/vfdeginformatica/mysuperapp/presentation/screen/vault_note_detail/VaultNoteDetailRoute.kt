package com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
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
import com.vfdeginformatica.mysuperapp.presentation.common.VaultSecureWindow
import com.vfdeginformatica.mysuperapp.presentation.common.findFragmentActivity
import com.vfdeginformatica.mysuperapp.presentation.components.toolbar.AppScaffold
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailEvent
import kotlinx.coroutines.launch

@Composable
fun VaultNoteDetailRoute(
    onNavigateUp: () -> Unit,
    viewModel: VaultNoteDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackBarHost = remember { SnackbarHostState() }
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }

    VaultSecureWindow()
    BackHandler { viewModel.onEvent(VaultNoteDetailEvent.Back) }
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                VaultNoteDetailEffect.NavigateUp -> onNavigateUp()
                is VaultNoteDetailEffect.ShowMessage -> launch { snackBarHost.showSnackbar(effect.message) }
            }
        }
    }

    AppScaffold(
        title = if (state.id == null) "Nova nota" else "Nota",
        canNavigateUp = true,
        onNavigateUp = { viewModel.onEvent(VaultNoteDetailEvent.Back) },
        snackBarHostState = snackBarHost,
        toolbarActions = {
            if (state.id != null && !state.isLocked) {
                IconButton(
                    onClick = { viewModel.onEvent(VaultNoteDetailEvent.MoveRequested) },
                    enabled = !state.isSaving,
                ) { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Mover para outra pasta") }
                IconButton(
                    onClick = { viewModel.onEvent(VaultNoteDetailEvent.DeleteRequested) },
                    enabled = !state.isSaving,
                ) { Icon(Icons.Default.Delete, contentDescription = "Excluir nota") }
            }
        },
    ) { padding ->
        VaultNoteDetailScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onUnlock = { viewModel.onEvent(VaultNoteDetailEvent.Unlock(activity)) },
            modifier = Modifier.padding(padding),
        )
    }
}
