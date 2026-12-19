package com.vfdeginformatica.mysuperapp.presentation.screen.vault_list

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.VaultFolder
import com.vfdeginformatica.mysuperapp.domain.model.VaultImportSummary
import com.vfdeginformatica.mysuperapp.domain.model.VaultStatus
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.CreateVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DeleteVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultEntriesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.ImportVaultFilesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.MoveVaultEntryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.MoveVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.OpenVaultUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RenameVaultFolderUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.VaultImportState
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.WipeVaultUseCase
import com.vfdeginformatica.mysuperapp.presentation.common.VAULT_ROOT_LABEL
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultFolderDialog
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.contract.VaultListUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class VaultListViewModel @Inject constructor(
    private val repository: VaultRepository,
    private val openVault: OpenVaultUseCase,
    private val wipeVault: WipeVaultUseCase,
    private val getEntries: GetVaultEntriesUseCase,
    private val importFiles: ImportVaultFilesUseCase,
    private val createFolder: CreateVaultFolderUseCase,
    private val renameFolder: RenameVaultFolderUseCase,
    private val moveFolder: MoveVaultFolderUseCase,
    private val deleteFolder: DeleteVaultFolderUseCase,
    private val moveEntry: MoveVaultEntryUseCase,
) : ViewModel() {
    private val state = MutableStateFlow(VaultListUiState())
    val uiState = state.asStateFlow()

    private val effects = Channel<VaultListEffect>(Channel.BUFFERED)
    val effect = effects.receiveAsFlow()

    private var uid: String? = null
    private var loadJob: Job? = null
    private var importJob: Job? = null
    private var autoPromptPending = true

    init {
        viewModelScope.launch {
            repository.observeUserId().collect {
                importJob?.cancel()
                uid = it
                state.value = VaultListUiState()
                refresh()
            }
        }
        viewModelScope.launch { repository.unlockedUserId.collect { refresh() } }
    }

    /** O prompt abre sozinho só na primeira vez que a tela encontra o cofre bloqueado. */
    fun consumeAutoPrompt(): Boolean = autoPromptPending.also { autoPromptPending = false }

    fun onEvent(event: VaultListEvent) {
        when (event) {
            VaultListEvent.Refresh -> refresh()
            is VaultListEvent.Create -> open(event.activity, create = true)
            is VaultListEvent.Unlock -> open(event.activity, create = false)
            VaultListEvent.Lock -> repository.lock()
            is VaultListEvent.QueryChanged -> state.update { it.copy(query = event.value) }
            is VaultListEvent.FilterChanged -> state.update { it.copy(filter = event.value) }
            VaultListEvent.PickerOpened -> repository.setExternalFlowActive(true)
            is VaultListEvent.FilesPicked -> import(event.uris)
            VaultListEvent.ImportCancelled -> {
                importJob?.cancel()
                state.update { it.copy(importProgress = null) }
                refresh()
            }
            VaultListEvent.WipeRequested -> state.update { it.copy(showWipeConfirmation = true) }
            VaultListEvent.WipeDismissed -> state.update { it.copy(showWipeConfirmation = false) }
            VaultListEvent.WipeConfirmed -> wipe()
            is VaultListEvent.OpenFolder -> state.update { it.copy(folderId = event.id, query = "") }
            VaultListEvent.CloseFolder -> state.update { it.copy(folderId = it.tree[it.currentFolderId]?.parentId) }
            VaultListEvent.NewFolderRequested -> state.update { it.copy(dialog = VaultFolderDialog.Create()) }
            is VaultListEvent.RenameFolderRequested -> state.update { current ->
                current.copy(dialog = current.tree[event.id]?.let { VaultFolderDialog.Rename(it.id, it.name) })
            }
            is VaultListEvent.FolderNameChanged -> state.update { current ->
                val name = event.value.take(VaultFolder.MAX_NAME_LENGTH)
                current.copy(
                    dialog = when (val dialog = current.dialog) {
                        is VaultFolderDialog.Create -> dialog.copy(name = name)
                        is VaultFolderDialog.Rename -> dialog.copy(name = name)
                        else -> dialog
                    },
                )
            }
            VaultListEvent.FolderNameConfirmed -> confirmFolderName()
            is VaultListEvent.DeleteFolderRequested -> state.update { current ->
                val folder = current.tree[event.id] ?: return@update current
                val inside = current.tree.subtree(folder.id)
                current.copy(
                    dialog = VaultFolderDialog.Delete(folder, current.entries.count { it.folderId in inside }, inside.size - 1),
                )
            }
            is VaultListEvent.DeleteFolderConfirmed -> confirmFolderDeletion(event.deleteItems)
            is VaultListEvent.MoveFolderRequested -> state.update { current ->
                val folder = current.tree[event.id] ?: return@update current
                current.copy(
                    dialog = VaultFolderDialog.Move(folder.id, folder.name, true, folder.parentId, current.tree.subtree(folder.id)),
                )
            }
            is VaultListEvent.MoveEntryRequested -> state.update { current ->
                val entry = current.entries.firstOrNull { it.id == event.id } ?: return@update current
                current.copy(
                    dialog = VaultFolderDialog.Move(entry.id, entry.name, false, current.tree[entry.folderId]?.id, emptySet()),
                )
            }
            is VaultListEvent.MoveTargetPicked -> confirmMove(event.folderId)
            VaultListEvent.DialogDismissed -> state.update { it.copy(dialog = null) }
        }
    }

    private fun confirmFolderName() {
        val owner = uid ?: return
        when (val dialog = state.value.dialog) {
            is VaultFolderDialog.Create -> change(createFolder(owner, state.value.currentFolderId, dialog.name)) { "Pasta criada" }
            is VaultFolderDialog.Rename -> change(renameFolder(owner, dialog.folderId, dialog.name)) { "Pasta renomeada" }
            else -> Unit
        }
    }

    private fun confirmFolderDeletion(deleteItems: Boolean) {
        val owner = uid ?: return
        val dialog = state.value.dialog as? VaultFolderDialog.Delete ?: return
        change(deleteFolder(owner, dialog.folder.id, deleteItems)) {
            if (deleteItems && dialog.itemCount > 0) "Pasta e itens apagados deste aparelho" else "Pasta apagada"
        }
    }

    private fun confirmMove(folderId: String?) {
        val owner = uid ?: return
        val dialog = state.value.dialog as? VaultFolderDialog.Move ?: return
        val target = state.value.tree[folderId]?.name ?: VAULT_ROOT_LABEL
        val message = { "\"${dialog.name}\" movido para $target" }
        if (dialog.isFolder) change(moveFolder(owner, dialog.id, folderId), message)
        else change(moveEntry(owner, dialog.id, folderId), message)
    }

    /** Fecha o diálogo, grava a alteração de organização e recarrega a lista. */
    private fun <T> change(operation: Flow<Resource<T>>, message: () -> String) {
        if (state.value.isWorking) return
        state.update { it.copy(dialog = null, isWorking = true) }
        viewModelScope.launch {
            operation.collect { result ->
                when (result) {
                    is Resource.Loading -> Unit
                    is Resource.Success -> {
                        state.update { it.copy(isWorking = false) }
                        effects.send(VaultListEffect.ShowMessage(message()))
                        refresh()
                    }
                    is Resource.Error -> {
                        state.update { it.copy(isWorking = false) }
                        effects.send(VaultListEffect.ShowMessage(result.message ?: "Não foi possível concluir a operação"))
                        refresh()
                    }
                }
            }
        }
    }

    private fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val owner = uid
            val status = repository.status(owner)
            if (uid != owner) return@launch
            // Importação não continua com o cofre fechado.
            if (status != VaultStatus.Unlocked) importJob?.cancel()
            state.update {
                if (status == VaultStatus.Unlocked) it.copy(status = status)
                else it.copy(
                    status = status, entries = emptyList(), folders = emptyList(), folderId = null, dialog = null,
                    isLoading = false, error = null, importProgress = null,
                )
            }
            if (status != VaultStatus.Unlocked || owner == null) return@launch
            getEntries(owner).collect { result ->
                if (uid != owner) return@collect
                state.update {
                    when (result) {
                        is Resource.Loading -> it.copy(isLoading = true, error = null)
                        is Resource.Success -> it.copy(
                            isLoading = false,
                            entries = result.data?.entries.orEmpty(),
                            folders = result.data?.folders.orEmpty(),
                            error = null,
                        )
                        is Resource.Error -> it.copy(isLoading = false, error = result.message)
                    }
                }
            }
        }
    }

    private fun open(activity: FragmentActivity?, create: Boolean) {
        val owner = uid ?: return
        if (state.value.isAuthenticating) return
        state.update { it.copy(isAuthenticating = true) }
        viewModelScope.launch {
            openVault(owner, activity, create).collect { result ->
                when (result) {
                    is Resource.Loading -> Unit
                    is Resource.Success -> {
                        state.update { it.copy(isAuthenticating = false) }
                        refresh()
                    }
                    is Resource.Error -> {
                        state.update { it.copy(isAuthenticating = false) }
                        effects.send(VaultListEffect.ShowMessage(result.message ?: "Não foi possível abrir o cofre"))
                        refresh()
                    }
                }
            }
        }
    }

    private fun import(uris: List<String>) {
        repository.setExternalFlowActive(false)
        val owner = uid ?: return
        if (uris.isEmpty() || importJob?.isActive == true) return
        // Os arquivos vão para a pasta que estava aberta quando o seletor foi fechado.
        val folderId = state.value.currentFolderId
        importJob = viewModelScope.launch {
            importFiles(owner, uris, folderId).collect { result ->
                when (result) {
                    is VaultImportState.Running -> state.update { it.copy(importProgress = result.progress) }
                    is VaultImportState.Finished -> {
                        state.update { it.copy(importProgress = null) }
                        effects.send(VaultListEffect.ShowMessage(result.summary.message()))
                        refresh()
                    }
                }
            }
        }
    }

    private fun wipe() {
        val owner = uid ?: return
        state.update { it.copy(showWipeConfirmation = false) }
        importJob?.cancel()
        viewModelScope.launch {
            wipeVault(owner).collect { result ->
                when (result) {
                    is Resource.Loading -> Unit
                    is Resource.Success -> {
                        effects.send(VaultListEffect.ShowMessage("Cofre apagado"))
                        refresh()
                    }
                    is Resource.Error -> {
                        effects.send(VaultListEffect.ShowMessage(result.message ?: "Não foi possível apagar o cofre"))
                        refresh()
                    }
                }
            }
        }
    }

    private fun VaultImportSummary.message(): String {
        val done = when (imported) {
            0 -> null
            1 -> "1 arquivo guardado. O original não foi apagado."
            else -> "$imported arquivos guardados. Os originais não foram apagados."
        }
        val problems = failed.takeIf { it.isNotEmpty() }?.let { names ->
            "Não foi possível guardar: ${names.joinToString(", ")}" + (lastError?.let { " ($it)" } ?: "")
        }
        return listOfNotNull(done, problems).joinToString(" ")
    }
}
