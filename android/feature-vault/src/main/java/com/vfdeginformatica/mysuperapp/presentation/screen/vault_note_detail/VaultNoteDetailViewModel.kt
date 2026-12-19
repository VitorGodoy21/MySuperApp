package com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DeleteVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultFoldersUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultNoteUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.MoveVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.OpenVaultUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.SaveVaultNoteUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.contract.VaultNoteDetailUiState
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
class VaultNoteDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: VaultRepository,
    private val getNote: GetVaultNoteUseCase,
    private val saveNote: SaveVaultNoteUseCase,
    private val deleteEntry: DeleteVaultEntryUseCase,
    private val openVault: OpenVaultUseCase,
    private val getFolders: GetVaultFoldersUseCase,
    private val moveEntry: MoveVaultEntryUseCase,
) : ViewModel() {

    companion object {
        const val ARG_ENTRY_ID = "entryId"
        const val ARG_FOLDER_ID = "folderId"
    }

    private val owner: String? = repository.currentUserId()
    private val initialId: String? = savedStateHandle.get<String>(ARG_ENTRY_ID)?.takeIf { it.isNotBlank() }

    private val state = MutableStateFlow(
        VaultNoteDetailUiState(
            id = initialId,
            isLoading = initialId != null,
            folderId = savedStateHandle.get<String>(ARG_FOLDER_ID)?.takeIf { it.isNotBlank() && initialId == null },
        ),
    )
    val uiState = state.asStateFlow()

    private val effects = Channel<VaultNoteDetailEffect>(Channel.BUFFERED)
    val effect = effects.receiveAsFlow()

    private var workJob: Job? = null
    private var left = false

    init {
        viewModelScope.launch {
            repository.observeUserId().collect { account ->
                // Outra conta nunca herda o rascunho desta.
                if (owner == null || account != owner) leave()
            }
        }
        viewModelScope.launch {
            repository.unlockedUserId.collect { unlocked ->
                val available = owner != null && unlocked == owner
                when {
                    available -> state.update { it.copy(isLocked = false) }
                    // Um rascunho alterado é preservado em memória para não perder o que foi digitado.
                    // Uma gravação em andamento termina sozinha (com sucesso ou erro) sem ser cancelada.
                    state.value.isDirty -> state.update { it.copy(isLocked = true, moveFolders = null) }
                    else -> leave()
                }
            }
        }
        initialId?.let(::load)
    }

    fun onEvent(event: VaultNoteDetailEvent) {
        when (event) {
            is VaultNoteDetailEvent.TitleChanged ->
                state.update { it.copy(title = event.value.take(VaultEntry.MAX_NAME_LENGTH)) }
            is VaultNoteDetailEvent.TextChanged ->
                state.update { it.copy(text = event.value.take(VaultEntry.MAX_NOTE_LENGTH)) }
            VaultNoteDetailEvent.Save -> save()
            VaultNoteDetailEvent.Back ->
                if (state.value.isDirty) state.update { it.copy(showDiscardConfirmation = true) }
                else leave()
            VaultNoteDetailEvent.DiscardDismissed -> state.update { it.copy(showDiscardConfirmation = false) }
            VaultNoteDetailEvent.DiscardConfirmed -> leave()
            VaultNoteDetailEvent.DeleteRequested -> state.update { it.copy(showDeleteConfirmation = true) }
            VaultNoteDetailEvent.DeleteDismissed -> state.update { it.copy(showDeleteConfirmation = false) }
            VaultNoteDetailEvent.DeleteConfirmed -> delete()
            is VaultNoteDetailEvent.Unlock -> unlock(event.activity)
            VaultNoteDetailEvent.MoveRequested -> requestMove()
            is VaultNoteDetailEvent.MoveTargetPicked -> move(event.folderId)
            VaultNoteDetailEvent.MoveDismissed -> state.update { it.copy(moveFolders = null) }
        }
    }

    private fun requestMove() {
        val userId = owner ?: return
        if (state.value.id == null || state.value.isLocked) return
        viewModelScope.launch {
            getFolders(userId).collect { result ->
                when (result) {
                    is Resource.Loading -> Unit
                    is Resource.Success -> state.update { it.copy(moveFolders = result.data.orEmpty()) }
                    is Resource.Error ->
                        effects.send(VaultNoteDetailEffect.ShowMessage(result.message ?: "Não foi possível ler as pastas"))
                }
            }
        }
    }

    private fun move(folderId: String?) {
        val userId = owner ?: return
        val id = state.value.id ?: return
        state.update { it.copy(moveFolders = null) }
        viewModelScope.launch {
            moveEntry(userId, id, folderId).collect { result ->
                when (result) {
                    is Resource.Loading -> Unit
                    is Resource.Success -> {
                        state.update { it.copy(folderId = result.data?.folderId) }
                        effects.send(VaultNoteDetailEffect.ShowMessage("Nota movida"))
                    }
                    is Resource.Error ->
                        effects.send(VaultNoteDetailEffect.ShowMessage(result.message ?: "Não foi possível mover a nota"))
                }
            }
        }
    }

    private fun leave() {
        if (left) return
        left = true
        workJob?.cancel()
        state.value = VaultNoteDetailUiState()
        viewModelScope.launch { effects.send(VaultNoteDetailEffect.NavigateUp) }
    }

    private fun load(id: String) {
        val userId = owner ?: return
        workJob = viewModelScope.launch {
            getNote(userId, id).collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isLoading = true, error = null) }
                    is Resource.Error -> state.update { it.copy(isLoading = false, error = result.message) }
                    is Resource.Success -> {
                        val note = result.data ?: return@collect
                        state.update {
                            it.copy(
                                isLoading = false,
                                title = note.entry.name, text = note.text,
                                savedTitle = note.entry.name, savedText = note.text,
                                folderId = note.entry.folderId,
                            )
                        }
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
            saveNote(userId, current.id, current.title, current.text, current.folderId).collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isSaving = true) }
                    is Resource.Error -> {
                        state.update { it.copy(isSaving = false) }
                        effects.send(VaultNoteDetailEffect.ShowMessage(result.message ?: "Não foi possível salvar a nota"))
                    }
                    is Resource.Success -> {
                        val entry = result.data ?: return@collect
                        // O que foi digitado durante a gravação continua marcado como não salvo.
                        state.update {
                            it.copy(
                                isSaving = false, id = entry.id,
                                title = if (it.title == current.title) entry.name else it.title,
                                savedTitle = entry.name, savedText = current.text,
                                folderId = entry.folderId,
                            )
                        }
                        effects.send(VaultNoteDetailEffect.ShowMessage("Nota salva"))
                    }
                }
            }
        }
    }

    private fun delete() {
        val userId = owner ?: return
        val id = state.value.id ?: return
        state.update { it.copy(showDeleteConfirmation = false) }
        workJob = viewModelScope.launch {
            deleteEntry(userId, id).collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isSaving = true) }
                    is Resource.Error -> {
                        state.update { it.copy(isSaving = false) }
                        effects.send(VaultNoteDetailEffect.ShowMessage(result.message ?: "Não foi possível excluir a nota"))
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
                        effects.send(VaultNoteDetailEffect.ShowMessage(result.message ?: "Não foi possível abrir o cofre"))
                    }
                }
            }
        }
    }
}
