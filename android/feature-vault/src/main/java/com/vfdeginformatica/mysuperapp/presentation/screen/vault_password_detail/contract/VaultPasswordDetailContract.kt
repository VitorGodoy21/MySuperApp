package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract

import androidx.fragment.app.FragmentActivity
import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordOptions

data class VaultPasswordDetailUiState(
    val form: VaultPassword = VaultPassword(),
    val saved: VaultPassword = VaultPassword(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
    val isPasswordVisible: Boolean = false,
    /** O cofre bloqueou com alterações não salvas: o formulário fica oculto até desbloquear de novo. */
    val isLocked: Boolean = false,
    val isAuthenticating: Boolean = false,
    val showDiscardConfirmation: Boolean = false,
    val showDeleteConfirmation: Boolean = false,
    /** Opções do gerador enquanto o diálogo está aberto; `null` = fechado. */
    val generator: VaultPasswordOptions? = null,
    val generated: String = "",
) {
    val isNew: Boolean get() = form.id.isBlank()
    val isDirty: Boolean get() = form != saved
    val canSave: Boolean
        get() = isDirty && form.validationError() == null && !isSaving && !isLoading && !isLocked
}

sealed interface VaultPasswordDetailEvent {
    data class TitleChanged(val value: String) : VaultPasswordDetailEvent
    data class UsernameChanged(val value: String) : VaultPasswordDetailEvent
    data class PasswordChanged(val value: String) : VaultPasswordDetailEvent
    data class UrlChanged(val value: String) : VaultPasswordDetailEvent
    data class NotesChanged(val value: String) : VaultPasswordDetailEvent
    data object FavoriteToggled : VaultPasswordDetailEvent
    data object VisibilityToggled : VaultPasswordDetailEvent
    data object CopyUsername : VaultPasswordDetailEvent
    data object CopyPassword : VaultPasswordDetailEvent
    data object GeneratorOpened : VaultPasswordDetailEvent
    data class GeneratorChanged(val options: VaultPasswordOptions) : VaultPasswordDetailEvent
    data object GeneratorRegenerate : VaultPasswordDetailEvent
    data object GeneratorAccepted : VaultPasswordDetailEvent
    data object GeneratorDismissed : VaultPasswordDetailEvent
    data object Save : VaultPasswordDetailEvent
    data object Back : VaultPasswordDetailEvent
    data object DiscardConfirmed : VaultPasswordDetailEvent
    data object DiscardDismissed : VaultPasswordDetailEvent
    data object DeleteRequested : VaultPasswordDetailEvent
    data object DeleteConfirmed : VaultPasswordDetailEvent
    data object DeleteDismissed : VaultPasswordDetailEvent
    data class Unlock(val activity: FragmentActivity?) : VaultPasswordDetailEvent
}

sealed interface VaultPasswordDetailEffect {
    data object NavigateUp : VaultPasswordDetailEffect
    data class ShowMessage(val message: String) : VaultPasswordDetailEffect
    data class Copy(val text: String, val message: String) : VaultPasswordDetailEffect
}
