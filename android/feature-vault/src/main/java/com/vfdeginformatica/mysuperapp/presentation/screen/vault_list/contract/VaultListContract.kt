package com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultFilter
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.VaultImportProgress
import com.vfdeginformatica.mysuperapp.domain.model.VaultStatus
import com.vfdeginformatica.mysuperapp.domain.model.VaultTree
import com.vfdeginformatica.mysuperapp.domain.model.filterVault
import com.vfdeginformatica.mysuperapp.domain.model.vaultSearchKey

/** Diálogo de pasta aberto na lista; só um por vez. */
sealed interface VaultFolderDialog {
    /** Nova pasta dentro da pasta aberta. */
    data class Create(val name: String = "") : VaultFolderDialog
    data class Rename(val folderId: String, val name: String) : VaultFolderDialog

    /** [itemCount] e [folderCount] contam tudo o que há dentro, em qualquer nível. */
    data class Delete(val folder: VaultFolder, val itemCount: Int, val folderCount: Int) : VaultFolderDialog

    /** Escolha do destino de uma pasta ([isFolder]) ou de um item. */
    data class Move(val id: String, val name: String, val isFolder: Boolean, val currentId: String?, val blockedIds: Set<String>) :
        VaultFolderDialog
}

data class VaultListUiState(
    /** `null` enquanto o estado do cofre ainda está sendo verificado. */
    val status: VaultStatus? = null,
    val entries: List<VaultEntry> = emptyList(),
    val folders: List<VaultFolder> = emptyList(),
    /** Pasta aberta; `null` = raiz. */
    val folderId: String? = null,
    val query: String = "",
    val filter: VaultFilter = VaultFilter.ALL,
    val isLoading: Boolean = false,
    val isAuthenticating: Boolean = false,
    /** Alteração de pasta sendo gravada. */
    val isWorking: Boolean = false,
    val error: String? = null,
    val importProgress: VaultImportProgress? = null,
    val showWipeConfirmation: Boolean = false,
    val dialog: VaultFolderDialog? = null,
) {
    val tree: VaultTree = VaultTree(folders)

    /** A pasta aberta pode ter sido apagada; nesse caso a lista mostra a raiz. */
    val currentFolderId: String? get() = tree[folderId]?.id
    val path: List<VaultFolder> get() = tree.path(currentFolderId)
    val isSearching: Boolean get() = query.isNotBlank()

    /** A busca procura no cofre inteiro; sem busca aparece só o conteúdo da pasta aberta. */
    val visibleEntries: List<VaultEntry>
        get() = if (isSearching) entries.filterVault(query, filter)
        else entries.filter { it.folderId == currentFolderId }.filterVault("", filter)

    val visibleFolders: List<VaultFolder>
        get() {
            if (!isSearching) return tree.children(currentFolderId)
            val key = query.trim().vaultSearchKey()
            return tree.folders.filter { it.name.vaultSearchKey().contains(key) }.sortedBy { it.name.vaultSearchKey() }
        }

    val isUnlocked: Boolean get() = status == VaultStatus.Unlocked

    /** Itens e subpastas diretamente dentro de [folderId]. */
    fun childCount(folderId: String): Int = entries.count { it.folderId == folderId } + tree.children(folderId).size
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

    data class OpenFolder(val id: String?) : VaultListEvent

    /** Sobe um nível. */
    data object CloseFolder : VaultListEvent
    data object NewFolderRequested : VaultListEvent
    data class RenameFolderRequested(val id: String) : VaultListEvent
    data class FolderNameChanged(val value: String) : VaultListEvent
    data object FolderNameConfirmed : VaultListEvent
    data class DeleteFolderRequested(val id: String) : VaultListEvent
    data class DeleteFolderConfirmed(val deleteItems: Boolean) : VaultListEvent
    data class MoveFolderRequested(val id: String) : VaultListEvent
    data class MoveEntryRequested(val id: String) : VaultListEvent
    data class MoveTargetPicked(val folderId: String?) : VaultListEvent
    data object DialogDismissed : VaultListEvent
}

sealed interface VaultListEffect {
    data class ShowMessage(val message: String) : VaultListEffect
}
