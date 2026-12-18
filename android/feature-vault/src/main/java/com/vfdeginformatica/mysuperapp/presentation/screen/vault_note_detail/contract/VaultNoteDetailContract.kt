package com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract

import androidx.fragment.app.FragmentActivity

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
    data class Unlock(val activity: FragmentActivity?) : VaultNoteDetailEvent
}

sealed interface VaultNoteDetailEffect {
    data object NavigateUp : VaultNoteDetailEffect
    data class ShowMessage(val message: String) : VaultNoteDetailEffect
}
