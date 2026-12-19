package com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder

data class VaultNoteDetailUiState(
    val id: String? = null,
    val title: String = "",
    val text: String = "",
    val savedTitle: String = "",
    val savedText: String = "",
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
    /** O cofre bloqueou com um rascunho não salvo: o texto fica oculto até desbloquear de novo. */
    val isLocked: Boolean = false,
    val isAuthenticating: Boolean = false,
    val showDiscardConfirmation: Boolean = false,
    val showDeleteConfirmation: Boolean = false,
    /** Pasta em que a nota está (ou em que a nota nova será criada). */
    val folderId: String? = null,
    /** Pastas do cofre enquanto o destino de "Mover para…" é escolhido; `null` = seletor fechado. */
    val moveFolders: List<VaultFolder>? = null,
) {
    val isDirty: Boolean get() = title != savedTitle || text != savedText
    val canSave: Boolean get() = isDirty && title.isNotBlank() && !isSaving && !isLoading && !isLocked
}

sealed interface VaultNoteDetailEvent {
    data class TitleChanged(val value: String) : VaultNoteDetailEvent
    data class TextChanged(val value: String) : VaultNoteDetailEvent
    data object Save : VaultNoteDetailEvent
    data object Back : VaultNoteDetailEvent
    data object DiscardConfirmed : VaultNoteDetailEvent
    data object DiscardDismissed : VaultNoteDetailEvent
    data object DeleteRequested : VaultNoteDetailEvent
    data object DeleteConfirmed : VaultNoteDetailEvent
    data object DeleteDismissed : VaultNoteDetailEvent
    data object MoveRequested : VaultNoteDetailEvent
    data class MoveTargetPicked(val folderId: String?) : VaultNoteDetailEvent
    data object MoveDismissed : VaultNoteDetailEvent
    data class Unlock(val activity: FragmentActivity?) : VaultNoteDetailEvent
}

sealed interface VaultNoteDetailEffect {
    data object NavigateUp : VaultNoteDetailEffect
    data class ShowMessage(val message: String) : VaultNoteDetailEffect
}
