package com.vfdeginformatica.mysuperapp.domain.model

/** Situação do bloqueio remoto da conta logada neste aparelho. */
enum class SecurityLockStatus {
    /** Esperando o servidor logo depois de abrir o app ou de entrar na conta; nada é mostrado. */
    CHECKING,

    UNLOCKED,

    /** Bloqueado pelo portal: o app só mostra a tela de senha. */
    LOCKED,

    /**
     * Sem bloqueio conhecido, mas faz tempo demais que o servidor não confirma (aparelho sem rede).
     * O app espera a conexão, porque um bloqueio pedido nesse intervalo não teria como chegar.
     */
    UNVERIFIED,
}

/** Resposta do servidor à senha digitada na tela de bloqueio remoto. */
sealed interface SecurityUnlockResult {
    data object Unlocked : SecurityUnlockResult

    /** [remainingAttempts] tentativas ainda livres antes de o servidor exigir espera. */
    data class WrongPassword(val remainingAttempts: Int) : SecurityUnlockResult

    data class TooManyAttempts(val retryAfterSeconds: Int) : SecurityUnlockResult

    /** Bloqueado sem senha cadastrada: só o portal consegue liberar. */
    data object NoPassword : SecurityUnlockResult

    /** Não foi possível falar com o servidor; o app continua bloqueado. */
    data class Failed(val message: String) : SecurityUnlockResult
}
