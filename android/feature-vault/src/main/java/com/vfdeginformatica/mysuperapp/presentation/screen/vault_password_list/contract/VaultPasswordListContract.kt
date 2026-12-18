package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract

import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordSection
import com.vfdeginformatica.mysuperapp.domain.model.toVaultSections

enum class VaultSyncBadge { OFF, SYNCED, PENDING, SYNCING, FAILED }

data class VaultPasswordListUiState(
    val passwords: List<VaultPassword> = emptyList(),
    val query: String = "",
    val isLoading: Boolean = true,
    val error: String? = null,
    val sync: VaultSyncBadge = VaultSyncBadge.OFF,
    /** O cofre fechou ou a conta mudou: a tela deve sair. Volta a false se o cofre reabrir antes disso. */
    val isClosed: Boolean = false,
) {
    val sections: List<VaultPasswordSection> get() = passwords.toVaultSections(query)
}

sealed interface VaultPasswordListEvent {
    data object Refresh : VaultPasswordListEvent
    data class QueryChanged(val value: String) : VaultPasswordListEvent
}

sealed interface VaultPasswordListEffect {
    data class ShowMessage(val message: String) : VaultPasswordListEffect
}
