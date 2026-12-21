package com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.contract

data class SecurityLockUiState(
    val password: String = "",
    val isChecking: Boolean = false,
    val isSigningOut: Boolean = false,
    val message: String? = null,
    /** Segundos de espera exigidos pelo servidor depois de muitas tentativas erradas. */
    val waitSeconds: Int = 0,
    /** O bloqueio não tem senha cadastrada: só o portal consegue liberar. */
    val portalOnly: Boolean = false,
) {
    val canSubmit: Boolean
        get() = password.isNotEmpty() && !isChecking && !isSigningOut && waitSeconds == 0 && !portalOnly

    val waitLabel: String
        get() = "%d:%02d".format(waitSeconds / 60, waitSeconds % 60)
}

sealed interface SecurityLockEvent {
    data class PasswordChanged(val value: String) : SecurityLockEvent
    data object Submit : SecurityLockEvent

    /** Tela "sem confirmação do servidor": consulta de novo. */
    data object Retry : SecurityLockEvent
    data object SignOut : SecurityLockEvent
}

sealed interface SecurityLockEffect {
    /** A conta saiu deste aparelho; o bloqueio continua valendo para ela. */
    data object SignedOut : SecurityLockEffect
}
