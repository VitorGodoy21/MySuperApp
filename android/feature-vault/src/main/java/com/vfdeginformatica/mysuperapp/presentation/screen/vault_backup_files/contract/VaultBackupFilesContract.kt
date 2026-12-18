package com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract

import com.vfdeginformatica.mysuperapp.domain.model.vaultSearchKey
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupItem
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupState

/** Envio ou download em andamento; só um por vez. */
data class VaultTransfer(val id: String, val name: String, val isDownload: Boolean, val bytes: Long = 0, val total: Long = 0)

data class VaultBackupFilesUiState(
    val items: List<VaultBackupItem> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val transfer: VaultTransfer? = null,
    /** Remoção da nuvem em andamento. */
    val isRemoving: Boolean = false,
    val pendingRemoval: VaultBackupItem? = null,
) {
    val isBusy: Boolean get() = transfer != null || isRemoving

    /** Itens deste aparelho, estejam ou não na nuvem. */
    val onDevice: List<VaultBackupItem>
        get() = items.filter { it.state != VaultBackupState.CLOUD_ONLY }.sortedBy { it.entry.name.vaultSearchKey() }

    /** Itens que existem só na nuvem e podem ser baixados. */
    val cloudOnly: List<VaultBackupItem>
        get() = items.filter { it.state == VaultBackupState.CLOUD_ONLY }.sortedBy { it.entry.name.vaultSearchKey() }

    val inCloudCount: Int get() = items.count { it.state != VaultBackupState.LOCAL_ONLY }
}

sealed interface VaultBackupFilesEvent {
    data object Refresh : VaultBackupFilesEvent
    data class Send(val id: String) : VaultBackupFilesEvent
    data class Download(val id: String) : VaultBackupFilesEvent
    data object CancelTransfer : VaultBackupFilesEvent
    data class RemoveRequested(val id: String) : VaultBackupFilesEvent
    data object RemoveConfirmed : VaultBackupFilesEvent
    data object RemoveDismissed : VaultBackupFilesEvent
}

sealed interface VaultBackupFilesEffect {
    data object NavigateUp : VaultBackupFilesEffect
    data class ShowMessage(val message: String) : VaultBackupFilesEffect
}
