package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordGenerator
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordOptions
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DeleteVaultPasswordUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultPasswordUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.OpenVaultUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.SaveVaultPasswordUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract.VaultPasswordDetailEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract.VaultPasswordDetailEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.contract.VaultPasswordDetailUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class VaultPasswordDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: VaultRepository,
    private val getPassword: GetVaultPasswordUseCase,
    private val savePassword: SaveVaultPasswordUseCase,
    private val deletePassword: DeleteVaultPasswordUseCase,
    private val openVault: OpenVaultUseCase,
) : ViewModel() {

    companion object {
        const val ARG_ENTRY_ID = "entryId"
    }

    private val owner: String? = repository.currentUserId()
    private val initialId: String? = savedStateHandle.get<String>(ARG_ENTRY_ID)?.takeIf { it.isNotBlank() }

    private val state = MutableStateFlow(VaultPasswordDetailUiState(isLoading = initialId != null))
    val uiState = state.asStateFlow()

    private val effects = Channel<VaultPasswordDetailEffect>(Channel.BUFFERED)
    val effect = effects.receiveAsFlow()

    private var workJob: Job? = null
    private var left = false

    init {
        viewModelScope.launch {
            // Outra conta nunca herda o rascunho desta.
            repository.observeUserId().collect { account -> if (owner == null || account != owner) leave() }
        }
        viewModelScope.launch {
            repository.unlockedUserId.collect { unlocked ->
                when {
                    owner != null && unlocked == owner -> state.update { it.copy(isLocked = false) }
                    // Alterações não salvas ficam em memória, ocultas, até o cofre abrir de novo.
                    state.value.isDirty ->
                        state.update { it.copy(isLocked = true, isPasswordVisible = false, generator = null, generated = "") }
                    else -> leave()
                }
            }
        }
        initialId?.let(::load)
    }

    fun onEvent(event: VaultPasswordDetailEvent) {
        when (event) {
            is VaultPasswordDetailEvent.TitleChanged -> edit { it.copy(title = event.value.take(VaultEntry.MAX_NAME_LENGTH)) }
            is VaultPasswordDetailEvent.UsernameChanged -> edit { it.copy(username = event.value.take(VaultPassword.MAX_FIELD_LENGTH)) }
            is VaultPasswordDetailEvent.PasswordChanged -> edit { it.copy(password = event.value.take(VaultPassword.MAX_FIELD_LENGTH)) }
            is VaultPasswordDetailEvent.UrlChanged -> edit { it.copy(url = event.value.take(VaultPassword.MAX_FIELD_LENGTH)) }
            is VaultPasswordDetailEvent.NotesChanged -> edit { it.copy(notes = event.value.take(VaultPassword.MAX_NOTES_LENGTH)) }
            VaultPasswordDetailEvent.FavoriteToggled -> edit { it.copy(isFavorite = !it.isFavorite) }
            VaultPasswordDetailEvent.VisibilityToggled -> state.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            VaultPasswordDetailEvent.CopyUsername -> copy(state.value.form.username, "Usuário copiado")
            VaultPasswordDetailEvent.CopyPassword -> copy(state.value.form.password, "Senha copiada")
            VaultPasswordDetailEvent.GeneratorOpened -> generate(VaultPasswordOptions())
            is VaultPasswordDetailEvent.GeneratorChanged -> generate(event.options)
            VaultPasswordDetailEvent.GeneratorRegenerate -> state.value.generator?.let(::generate)
            VaultPasswordDetailEvent.GeneratorDismissed -> state.update { it.copy(generator = null, generated = "") }
            VaultPasswordDetailEvent.GeneratorAccepted -> state.update {
                if (it.generated.isEmpty()) it
                else it.copy(form = it.form.copy(password = it.generated), generator = null, generated = "", isPasswordVisible = true)
            }
            VaultPasswordDetailEvent.Save -> save()
            VaultPasswordDetailEvent.Back ->
                if (state.value.isDirty) state.update { it.copy(showDiscardConfirmation = true) }
                else leave()
            VaultPasswordDetailEvent.DiscardDismissed -> state.update { it.copy(showDiscardConfirmation = false) }
            VaultPasswordDetailEvent.DiscardConfirmed -> leave()
            VaultPasswordDetailEvent.DeleteRequested -> state.update { it.copy(showDeleteConfirmation = true) }
            VaultPasswordDetailEvent.DeleteDismissed -> state.update { it.copy(showDeleteConfirmation = false) }
            VaultPasswordDetailEvent.DeleteConfirmed -> delete()
            is VaultPasswordDetailEvent.Unlock -> unlock(event.activity)
        }
    }

    private fun edit(change: (VaultPassword) -> VaultPassword) {
        state.update { if (it.isLocked || it.isLoading) it else it.copy(form = change(it.form)) }
    }

    private fun copy(text: String, message: String) {
        if (text.isEmpty() || state.value.isLocked) return
        viewModelScope.launch { effects.send(VaultPasswordDetailEffect.Copy(text, message)) }
    }

    private fun generate(options: VaultPasswordOptions) {
        val bounded = options.copy(
            length = options.length.coerceIn(VaultPasswordGenerator.MIN_LENGTH, VaultPasswordGenerator.MAX_LENGTH),
        )
        state.update {
            it.copy(generator = bounded, generated = if (bounded.isValid) VaultPasswordGenerator.generate(bounded) else "")
        }
    }

    private fun leave() {
        if (left) return
        left = true
        workJob?.cancel()
        state.value = VaultPasswordDetailUiState()
        viewModelScope.launch { effects.send(VaultPasswordDetailEffect.NavigateUp) }
    }

    private fun load(id: String) {
        val userId = owner ?: return
        workJob = viewModelScope.launch {
            getPassword(userId, id).collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isLoading = true, error = null) }
                    is Resource.Error -> state.update { it.copy(isLoading = false, error = result.message) }
                    is Resource.Success -> {
                        val password = result.data ?: return@collect
                        state.update { it.copy(isLoading = false, form = password, saved = password) }
                    }
                }
            }
        }
    }

    private fun save() {
        val userId = owner ?: return
        val current = state.value
        if (!current.canSave) return
        workJob = viewModelScope.launch {
            savePassword(userId, current.form).collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isSaving = true) }
                    is Resource.Error -> {
                        state.update { it.copy(isSaving = false) }
                        effects.send(VaultPasswordDetailEffect.ShowMessage(result.message ?: "Não foi possível salvar a senha"))
                    }
                    is Resource.Success -> {
                        val saved = result.data ?: return@collect
                        // O que foi digitado durante a gravação continua marcado como não salvo.
                        state.update {
                            val typedMeanwhile = it.form != current.form
                            it.copy(
                                isSaving = false,
                                saved = saved,
                                form = if (typedMeanwhile) {
                                    it.form.copy(id = saved.id, createdAt = saved.createdAt, updatedAt = saved.updatedAt)
                                } else {
                                    saved
                                },
                            )
                        }
                        effects.send(VaultPasswordDetailEffect.ShowMessage("Senha salva"))
                    }
                }
            }
        }
    }

    private fun delete() {
        val userId = owner ?: return
        val id = state.value.form.id.takeIf { it.isNotBlank() } ?: return
        state.update { it.copy(showDeleteConfirmation = false) }
        workJob = viewModelScope.launch {
            deletePassword(userId, id).collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isSaving = true) }
                    is Resource.Error -> {
                        state.update { it.copy(isSaving = false) }
                        effects.send(VaultPasswordDetailEffect.ShowMessage(result.message ?: "Não foi possível excluir a senha"))
                    }
                    is Resource.Success -> leave()
                }
            }
        }
    }

    private fun unlock(activity: FragmentActivity?) {
        val userId = owner ?: return
        if (state.value.isAuthenticating) return
        state.update { it.copy(isAuthenticating = true) }
        viewModelScope.launch {
            openVault(userId, activity, create = false).collect { result ->
                when (result) {
                    is Resource.Loading -> Unit
                    is Resource.Success -> state.update { it.copy(isAuthenticating = false) }
                    is Resource.Error -> {
                        state.update { it.copy(isAuthenticating = false) }
                        effects.send(VaultPasswordDetailEffect.ShowMessage(result.message ?: "Não foi possível abrir o cofre"))
                    }
                }
            }
        }
    }
}
