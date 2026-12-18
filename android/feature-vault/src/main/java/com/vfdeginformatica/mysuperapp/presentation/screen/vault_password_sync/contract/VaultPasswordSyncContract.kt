package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.domain.model.VaultRecoveryKey
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.VaultSyncStatus

data class VaultPasswordSyncUiState(
    val status: VaultSyncStatus? = null,
    val isLoading: Boolean = true,
    val isWorking: Boolean = false,
    val error: String? = null,
    /** Chave recém-gerada, ainda não ativada: o usuário precisa anotá-la e confirmar. */
    val newKey: String? = null,
    val confirmation: String = "",
    /** Texto digitado ao conectar a um backup existente; `null` = diálogo fechado. */
    val keyInput: String? = null,
    /** Chave exibida a pedido, depois de nova autenticação. */
    val revealedKey: String? = null,
    /** Confirmação de desativar; `true` = apagar também o backup da nuvem. */
    val disableWithRemote: Boolean? = null,
) {
    val canConfirmNewKey: Boolean
        get() = newKey != null && !isWorking &&
            confirmation.trim().uppercase() == VaultRecoveryKey.lastGroup(newKey)
}

sealed interface VaultPasswordSyncEvent {
    data object Refresh : VaultPasswordSyncEvent
    data object EnableRequested : VaultPasswordSyncEvent
    data class ConfirmationChanged(val value: String) : VaultPasswordSyncEvent
    data object EnableConfirmed : VaultPasswordSyncEvent
    data object EnableCancelled : VaultPasswordSyncEvent
    data object ConnectRequested : VaultPasswordSyncEvent
    data class KeyInputChanged(val value: String) : VaultPasswordSyncEvent
    data object ConnectConfirmed : VaultPasswordSyncEvent
    data object ConnectCancelled : VaultPasswordSyncEvent
    data object SyncNow : VaultPasswordSyncEvent
    data class RevealKey(val activity: FragmentActivity?) : VaultPasswordSyncEvent
    data object HideKey : VaultPasswordSyncEvent
    data class DisableRequested(val deleteRemote: Boolean) : VaultPasswordSyncEvent
    data object DisableConfirmed : VaultPasswordSyncEvent
    data object DisableDismissed : VaultPasswordSyncEvent
}

sealed interface VaultPasswordSyncEffect {
    data object NavigateUp : VaultPasswordSyncEffect
    data class ShowMessage(val message: String) : VaultPasswordSyncEffect
}
