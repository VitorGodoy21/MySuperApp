package com.vfdeginformatica.mysuperapp.presentation.screen.security_lock

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.contract.SecurityLockEffect

/**
 * Mostrada no lugar de toda a navegação enquanto a conta está bloqueada pelo portal ou, com
 * [needsConnection], enquanto o servidor não confirma que não há bloqueio. Voltar leva o app para
 * segundo plano em vez de sair da tela.
 */
@Composable
fun SecurityLockRoute(
    needsConnection: Boolean,
    modifier: Modifier = Modifier,
    onSignedOut: () -> Unit = {},
    viewModel: SecurityLockViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activity = LocalContext.current.findActivity()

    BackHandler { activity?.moveTaskToBack(true) }

    // A senha não aparece em capturas de tela nem na lista de apps recentes.
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                SecurityLockEffect.SignedOut -> onSignedOut()
            }
        }
    }

    SecurityLockScreen(state = state, onEvent = viewModel::onEvent, modifier = modifier, needsConnection = needsConnection)
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
