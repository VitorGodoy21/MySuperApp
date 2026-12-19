package com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract

import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.VaultPreview

data class VaultFileViewUiState(
    val entry: VaultEntry? = null,
    val preview: VaultPreview? = null,
    val isLoading: Boolean = true,
    val isWorking: Boolean = false,
    val error: String? = null,
    /** Texto em edição no diálogo de renomear; `null` = diálogo fechado. */
    val renameDraft: String? = null,
    val showDeleteConfirmation: Boolean = false,
    /** Pastas do cofre enquanto o destino de "Mover para…" é escolhido; `null` = seletor fechado. */
    val moveFolders: List<VaultFolder>? = null,
)

sealed interface VaultFileViewEvent {
    data object Reload : VaultFileViewEvent
    data object PickerOpened : VaultFileViewEvent
    data class ExportPicked(val uri: String?) : VaultFileViewEvent
    data object RenameRequested : VaultFileViewEvent
    data class RenameChanged(val value: String) : VaultFileViewEvent
    data object RenameConfirmed : VaultFileViewEvent
    data object RenameDismissed : VaultFileViewEvent
    data object DeleteRequested : VaultFileViewEvent
    data object DeleteConfirmed : VaultFileViewEvent
    data object DeleteDismissed : VaultFileViewEvent
    data object MoveRequested : VaultFileViewEvent
    data class MoveTargetPicked(val folderId: String?) : VaultFileViewEvent
    data object MoveDismissed : VaultFileViewEvent
}

sealed interface VaultFileViewEffect {
    data object NavigateUp : VaultFileViewEffect
    data class ShowMessage(val message: String) : VaultFileViewEffect
}
