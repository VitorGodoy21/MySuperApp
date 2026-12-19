package com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.repository.VaultLockedException
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSeekableContent
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DeleteVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.ExportVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultFoldersUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.MoveVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.LoadVaultPreviewUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RenameVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract.VaultFileViewEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract.VaultFileViewEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.contract.VaultFileViewUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@HiltViewModel
class VaultFileViewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: VaultRepository,
    private val getEntry: GetVaultEntryUseCase,
    private val loadPreview: LoadVaultPreviewUseCase,
    private val exportEntry: ExportVaultEntryUseCase,
    private val renameEntry: RenameVaultEntryUseCase,
    private val deleteEntry: DeleteVaultEntryUseCase,
    private val getFolders: GetVaultFoldersUseCase,
    private val moveEntry: MoveVaultEntryUseCase,
) : ViewModel() {

    companion object {
        const val ARG_ENTRY_ID = "entryId"
    }

    private val entryId: String = savedStateHandle.get<String>(ARG_ENTRY_ID).orEmpty()
    private val owner: String? = repository.currentUserId()

    private val state = MutableStateFlow(VaultFileViewUiState())
    val uiState = state.asStateFlow()

    private val effects = Channel<VaultFileViewEffect>(Channel.BUFFERED)
    val effect = effects.receiveAsFlow()

    private var loadJob: Job? = null
    private var workJob: Job? = null

    init {
        viewModelScope.launch {
            // Conta trocada ou cofre bloqueado: o conteúdo decifrado sai da tela.
            combine(repository.observeUserId(), repository.unlockedUserId) { account, unlocked ->
                owner != null && account == owner && unlocked == owner
            }.distinctUntilChanged().collect { available ->
                if (!available) {
                    loadJob?.cancel()
                    workJob?.cancel()
                    state.value = VaultFileViewUiState(isLoading = false)
                    effects.send(VaultFileViewEffect.NavigateUp)
                }
            }
        }
        load()
    }

    fun onEvent(event: VaultFileViewEvent) {
        when (event) {
            VaultFileViewEvent.Reload -> load()
            VaultFileViewEvent.PickerOpened -> repository.setExternalFlowActive(true)
            is VaultFileViewEvent.ExportPicked -> export(event.uri)
            VaultFileViewEvent.RenameRequested -> state.update { it.copy(renameDraft = it.entry?.name) }
            is VaultFileViewEvent.RenameChanged ->
                state.update { it.copy(renameDraft = event.value.take(VaultEntry.MAX_NAME_LENGTH)) }
            VaultFileViewEvent.RenameDismissed -> state.update { it.copy(renameDraft = null) }
            VaultFileViewEvent.RenameConfirmed -> rename()
            VaultFileViewEvent.DeleteRequested -> state.update { it.copy(showDeleteConfirmation = true) }
            VaultFileViewEvent.DeleteDismissed -> state.update { it.copy(showDeleteConfirmation = false) }
            VaultFileViewEvent.DeleteConfirmed -> delete()
            VaultFileViewEvent.MoveRequested -> requestMove()
            is VaultFileViewEvent.MoveTargetPicked -> move(event.folderId)
            VaultFileViewEvent.MoveDismissed -> state.update { it.copy(moveFolders = null) }
        }
    }

    private fun requestMove() {
        val userId = owner ?: return
        if (state.value.isWorking) return
        work(getFolders(userId)) { folders -> state.update { it.copy(moveFolders = folders) } }
    }

    private fun move(folderId: String?) {
        val userId = owner ?: return
        if (state.value.isWorking) return
        state.update { it.copy(moveFolders = null) }
        work(moveEntry(userId, entryId, folderId)) { moved ->
            state.update { it.copy(entry = moved) }
            effects.send(VaultFileViewEffect.ShowMessage("Item movido"))
        }
    }

    private fun load() {
        val userId = owner ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            getEntry(userId, entryId).collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isLoading = true, error = null) }
                    is Resource.Error -> state.update { it.copy(isLoading = false, error = result.message) }
                    is Resource.Success -> {
                        val entry = result.data ?: return@collect
                        state.update { it.copy(entry = entry) }
                        loadPreview(userId, entry).collect { preview ->
                            state.update {
                                when (preview) {
                                    is Resource.Loading -> it.copy(isLoading = true, error = null)
                                    is Resource.Success -> it.copy(isLoading = false, preview = preview.data)
                                    is Resource.Error -> it.copy(isLoading = false, error = preview.message)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun export(uri: String?) {
        repository.setExternalFlowActive(false)
        val userId = owner ?: return
        if (uri == null || state.value.isWorking) return
        work(exportEntry(userId, entryId, uri)) {
            effects.send(VaultFileViewEffect.ShowMessage("Cópia exportada. Ela fica fora do cofre, sem criptografia."))
        }
    }

    private fun rename() {
        val userId = owner ?: return
        val name = state.value.renameDraft ?: return
        if (state.value.isWorking) return
        state.update { it.copy(renameDraft = null) }
        work(renameEntry(userId, entryId, name)) { renamed -> state.update { it.copy(entry = renamed) } }
    }

    private fun delete() {
        val userId = owner ?: return
        if (state.value.isWorking) return
        state.update { it.copy(showDeleteConfirmation = false) }
        work(deleteEntry(userId, entryId)) { effects.send(VaultFileViewEffect.NavigateUp) }
    }

    private fun <T> work(operation: Flow<Resource<T>>, onSuccess: suspend (T) -> Unit) {
        workJob = viewModelScope.launch {
            operation.collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isWorking = true) }
                    is Resource.Success -> {
                        state.update { it.copy(isWorking = false) }
                        @Suppress("UNCHECKED_CAST")
                        onSuccess(result.data as T)
                    }
                    is Resource.Error -> {
                        state.update { it.copy(isWorking = false) }
                        effects.send(VaultFileViewEffect.ShowMessage(result.message ?: "Não foi possível concluir a operação"))
                    }
                }
            }
        }
    }

    /**
     * Chamado pelo player numa thread dele, a cada abertura ou salto do vídeo. Falha se o cofre
     * estiver bloqueado ou a conta tiver mudado.
     */
    fun openVideo(): VaultSeekableContent {
        val userId = owner ?: throw VaultLockedException()
        return runBlocking { repository.openContent(userId, entryId) }
    }

    override fun onCleared() {
        repository.clearTemp()
    }
}
