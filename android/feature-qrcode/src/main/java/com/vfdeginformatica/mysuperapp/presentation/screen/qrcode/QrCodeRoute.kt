package com.vfdeginformatica.mysuperapp.presentation.screen.qrcode

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vfdeginformatica.mysuperapp.Screen
import com.vfdeginformatica.mysuperapp.domain.model.QrCode
import com.vfdeginformatica.mysuperapp.navigation.SharedQrCodeRoutes
import com.vfdeginformatica.mysuperapp.presentation.components.toolbar.AppScaffold
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.navigateToAccessLogMap
import com.vfdeginformatica.mysuperapp.presentation.screen.qrcode.contract.QrCodeEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.qrcode.contract.QrCodeEvent

@Composable
fun QrCodeRoute(
    viewModel: QrCodeViewModel,
    navController: NavHostController,
    qrCode: QrCode
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackBarHost: SnackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    BackHandler(enabled = state.isDeleting) {}

    LaunchedEffect(qrCode) {
        viewModel.onEvent(QrCodeEvent.OnQrCodeLoaded(qrCode))
    }

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is QrCodeEffect.ShowToast -> {
                    snackBarHost.showSnackbar(effect.message)
                }
                is QrCodeEffect.Deleted -> {
                    val message = if (effect.imageCleanupFailed) {
                        "QR Code excluído, mas não foi possível excluir a imagem do armazenamento."
                    } else {
                        "QR Code excluído com sucesso."
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    if (!navController.popBackStack(SharedQrCodeRoutes.QR_CODE_LIST, false)) {
                        navController.navigate(SharedQrCodeRoutes.QR_CODE_LIST) {
                            popUpTo(SharedQrCodeRoutes.QR_CODE_DETAIL) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
            }
        }
    }

    AppScaffold(
        title = "Editar QR Code",
        canNavigateUp = true,
        onNavigateUp = { if (!state.isDeleting) navController.popBackStack() },
        snackBarHostState = snackBarHost
    ) { padding ->
        QrCodeScreen(
            uiState = state,
            onEvent = viewModel::onEvent,
            onViewAccessLogs = { qrCodeId ->
                navController.navigateToAccessLogMap(qrCodeId)
            },
            onViewMural = { qrCodeId, identifier ->
                navController.navigate(Screen.MuralCommentsScreen.createRoute(qrCodeId, identifier))
            },
            onOpenSpotifyConnection = {
                navController.navigate(SharedQrCodeRoutes.SPOTIFY_CONNECTION)
            },
            modifier = Modifier.padding(padding)
        )
    }
}

