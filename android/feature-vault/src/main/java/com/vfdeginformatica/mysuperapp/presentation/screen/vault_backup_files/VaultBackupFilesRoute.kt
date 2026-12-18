package com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vfdeginformatica.mysuperapp.presentation.common.VaultSecureWindow
import com.vfdeginformatica.mysuperapp.presentation.components.toolbar.AppScaffold
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesEffect
import kotlinx.coroutines.launch

@Composable
fun VaultBackupFilesRoute(
    onNavigateUp: () -> Unit,
    viewModel: VaultBackupFilesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackBarHost = remember { SnackbarHostState() }

    VaultSecureWindow()
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                VaultBackupFilesEffect.NavigateUp -> onNavigateUp()
                is VaultBackupFilesEffect.ShowMessage -> launch { snackBarHost.showSnackbar(effect.message) }
            }
        }
    }

    AppScaffold(
        title = "Arquivos e notas na nuvem",
        canNavigateUp = true,
        onNavigateUp = onNavigateUp,
        snackBarHostState = snackBarHost,
    ) { padding ->
        VaultBackupFilesScreen(state, viewModel::onEvent, Modifier.padding(padding))
    }
}
