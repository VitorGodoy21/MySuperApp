package com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract

import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.VaultTree
import com.vfdeginformatica.mysuperapp.domain.model.vaultSearchKey
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupItem
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupState

/** Envio ou download em andamento; só um por vez. Em um lote, [index] de [count]. */
data class VaultTransfer(
    val id: String,
    val name: String,
    val isDownload: Boolean,
    val bytes: Long = 0,
    val total: Long = 0,
    val index: Int = 1,
    val count: Int = 1,
)

/** Envio ou download de uma pasta inteira aguardando confirmação. */
data class VaultPendingBatch(val folderName: String?, val isDownload: Boolean, val entries: List<VaultEntry>) {
    val bytes: Long get() = entries.sumOf { it.size }
}

/** Resumo do que há dentro de uma pasta, em qualquer nível. */
data class VaultFolderBackup(val total: Int, val inCloud: Int, val toSend: Int, val toDownload: Int)

data class VaultBackupFilesUiState(
    val items: List<VaultBackupItem> = emptyList(),
    /** Pastas deste aparelho e as que só existem na nuvem. */
    val folders: List<VaultFolder> = emptyList(),
    /** Pasta aberta; `null` = raiz. */
    val folderId: String? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val transfer: VaultTransfer? = null,
    /** Remoção da nuvem em andamento. */
    val isRemoving: Boolean = false,
    val pendingRemoval: VaultBackupItem? = null,
    val pendingBatch: VaultPendingBatch? = null,
) {
    val tree: VaultTree = VaultTree(folders)

    val isBusy: Boolean get() = transfer != null || isRemoving

    val currentFolderId: String? get() = tree[folderId]?.id
    val path: List<VaultFolder> get() = tree.path(currentFolderId)
    val visibleFolders: List<VaultFolder> get() = tree.children(currentFolderId)

    private val here: List<VaultBackupItem>
        get() = items.filter { tree[it.entry.folderId]?.id == currentFolderId }.sortedBy { it.entry.name.vaultSearchKey() }

    /** Itens da pasta aberta que estão neste aparelho, estejam ou não na nuvem. */
    val onDevice: List<VaultBackupItem> get() = here.filter { it.state != VaultBackupState.CLOUD_ONLY }

    /** Itens da pasta aberta que existem só na nuvem e podem ser baixados. */
    val cloudOnly: List<VaultBackupItem> get() = here.filter { it.state == VaultBackupState.CLOUD_ONLY }

    val inCloudCount: Int get() = items.count { it.state != VaultBackupState.LOCAL_ONLY }
    val onDeviceCount: Int get() = items.count { it.state != VaultBackupState.CLOUD_ONLY }

    /** Itens de [folderId] e de tudo o que há dentro dela; `null` = o cofre inteiro. */
    fun itemsUnder(folderId: String?): List<VaultBackupItem> {
        if (folderId == null) return items
        val inside = tree.subtree(folderId)
        return items.filter { tree[it.entry.folderId]?.id in inside }
    }

    fun summary(folderId: String?): VaultFolderBackup {
        val inside = itemsUnder(folderId)
        return VaultFolderBackup(
            total = inside.size,
            inCloud = inside.count { it.state != VaultBackupState.LOCAL_ONLY },
            toSend = toSend(folderId).size,
            toDownload = toDownload(folderId).size,
        )
    }

    /** O que falta na nuvem. Itens com versão mais nova lá não entram: enviar os sobrescreveria. */
    fun toSend(folderId: String?): List<VaultEntry> = itemsUnder(folderId)
        .filter { it.state == VaultBackupState.LOCAL_ONLY || it.state == VaultBackupState.OUTDATED }
        .map { it.entry }.sortedBy { it.name.vaultSearchKey() }

    /** O que só existe na nuvem. Versões mais novas de itens deste aparelho são baixadas uma a uma. */
    fun toDownload(folderId: String?): List<VaultEntry> = itemsUnder(folderId)
        .filter { it.state == VaultBackupState.CLOUD_ONLY }
        .map { it.entry }.sortedBy { it.name.vaultSearchKey() }
}

sealed interface VaultBackupFilesEvent {
    data object Refresh : VaultBackupFilesEvent
    data class Send(val id: String) : VaultBackupFilesEvent
    data class Download(val id: String) : VaultBackupFilesEvent
    data object CancelTransfer : VaultBackupFilesEvent
    data class RemoveRequested(val id: String) : VaultBackupFilesEvent
    data object RemoveConfirmed : VaultBackupFilesEvent
    data object RemoveDismissed : VaultBackupFilesEvent

    data class OpenFolder(val id: String?) : VaultBackupFilesEvent

    /** Sobe um nível. */
    data object CloseFolder : VaultBackupFilesEvent

    /** `null` = tudo o que há no cofre. */
    data class SendFolderRequested(val id: String?) : VaultBackupFilesEvent
    data class DownloadFolderRequested(val id: String?) : VaultBackupFilesEvent
    data object BatchConfirmed : VaultBackupFilesEvent
    data object BatchDismissed : VaultBackupFilesEvent
}

sealed interface VaultBackupFilesEffect {
    data object NavigateUp : VaultBackupFilesEffect
    data class ShowMessage(val message: String) : VaultBackupFilesEffect
}
