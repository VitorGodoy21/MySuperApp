package com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract.VaultFileViewEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract.VaultFileViewEvent
import kotlinx.coroutines.launch

@Composable
fun VaultFileViewRoute(
    onNavigateUp: () -> Unit,
    viewModel: VaultFileViewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackBarHost = remember { SnackbarHostState() }

    VaultSecureWindow()
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                VaultFileViewEffect.NavigateUp -> onNavigateUp()
                is VaultFileViewEffect.ShowMessage -> launch { snackBarHost.showSnackbar(effect.message) }
            }
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        viewModel.onEvent(VaultFileViewEvent.ExportPicked(uri?.toString()))
    }

    AppScaffold(
        title = "Arquivo do cofre",
        canNavigateUp = true,
        onNavigateUp = onNavigateUp,
        snackBarHostState = snackBarHost,
        toolbarActions = {
            val entry = state.entry
            if (entry != null) {
                IconButton(
                    onClick = {
                        viewModel.onEvent(VaultFileViewEvent.PickerOpened)
                        exporter.launch(entry.name)
                    },
                    enabled = !state.isWorking,
                ) { Icon(Icons.Default.Download, contentDescription = "Exportar cópia") }
                IconButton(
                    onClick = { viewModel.onEvent(VaultFileViewEvent.MoveRequested) },
                    enabled = !state.isWorking,
                ) { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Mover para outra pasta") }
                IconButton(
                    onClick = { viewModel.onEvent(VaultFileViewEvent.RenameRequested) },
                    enabled = !state.isWorking,
                ) { Icon(Icons.Default.Edit, contentDescription = "Renomear") }
                IconButton(
                    onClick = { viewModel.onEvent(VaultFileViewEvent.DeleteRequested) },
                    enabled = !state.isWorking,
                ) { Icon(Icons.Default.Delete, contentDescription = "Excluir") }
            }
        },
    ) { padding ->
        VaultFileViewScreen(state, viewModel::onEvent, viewModel::openVideo, Modifier.padding(padding))
    }
}
