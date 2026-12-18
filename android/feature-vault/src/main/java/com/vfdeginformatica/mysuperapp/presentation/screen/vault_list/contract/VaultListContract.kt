package com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultFilter
import com.vfdeginformatica.mysuperapp.domain.model.VaultImportProgress
import com.vfdeginformatica.mysuperapp.domain.model.VaultStatus
import com.vfdeginformatica.mysuperapp.domain.model.filterVault

data class VaultListUiState(
    /** `null` enquanto o estado do cofre ainda está sendo verificado. */
    val status: VaultStatus? = null,
    val entries: List<VaultEntry> = emptyList(),
    val query: String = "",
    val filter: VaultFilter = VaultFilter.ALL,
    val isLoading: Boolean = false,
    val isAuthenticating: Boolean = false,
    val error: String? = null,
    val importProgress: VaultImportProgress? = null,
    val showWipeConfirmation: Boolean = false,
) {
    val visibleEntries: List<VaultEntry> get() = entries.filterVault(query, filter)
    val isUnlocked: Boolean get() = status == VaultStatus.Unlocked
}

sealed interface VaultListEvent {
    data object Refresh : VaultListEvent
    data class Create(val activity: FragmentActivity?) : VaultListEvent
    data class Unlock(val activity: FragmentActivity?) : VaultListEvent
    data object Lock : VaultListEvent
    data class QueryChanged(val value: String) : VaultListEvent
    data class FilterChanged(val value: VaultFilter) : VaultListEvent
    data object PickerOpened : VaultListEvent
    data class FilesPicked(val uris: List<String>) : VaultListEvent
    data object ImportCancelled : VaultListEvent
    data object WipeRequested : VaultListEvent
    data object WipeDismissed : VaultListEvent
    data object WipeConfirmed : VaultListEvent
}

sealed interface VaultListEffect {
    data class ShowMessage(val message: String) : VaultListEffect
}
