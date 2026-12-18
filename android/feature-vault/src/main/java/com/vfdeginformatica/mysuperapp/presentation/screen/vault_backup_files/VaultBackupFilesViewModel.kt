package com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupState
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultBackupItemsUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RemoveVaultBackupItemUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.TransferVaultBackupItemUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.VaultTransferState
import com.vfdeginformatica.mysuperapp.presentation.common.availabilityFor
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultBackupFilesUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.contract.VaultTransfer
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
class VaultBackupFilesViewModel @Inject constructor(
    private val repository: VaultRepository,
    private val getItems: GetVaultBackupItemsUseCase,
    private val transferItem: TransferVaultBackupItemUseCase,
    private val removeItem: RemoveVaultBackupItemUseCase,
) : ViewModel() {
    private val owner: String? = repository.currentUserId()

    private val state = MutableStateFlow(VaultBackupFilesUiState())
    val uiState = state.asStateFlow()

    private val effects = Channel<VaultBackupFilesEffect>(Channel.BUFFERED)
    val effect = effects.receiveAsFlow()

    private var loadJob: Job? = null
    private var workJob: Job? = null

    init {
        viewModelScope.launch {
            repository.availabilityFor(owner).collect { available ->
                if (!available) {
                    // Com o cofre fechado não há como ler nem gravar conteúdo: o envio em andamento para.
                    loadJob?.cancel()
                    workJob?.cancel()
                    state.value = VaultBackupFilesUiState(isLoading = false)
                    effects.send(VaultBackupFilesEffect.NavigateUp)
                }
            }
        }
        refresh()
    }

    fun onEvent(event: VaultBackupFilesEvent) {
        when (event) {
            VaultBackupFilesEvent.Refresh -> refresh()
            is VaultBackupFilesEvent.Send -> transfer(event.id, download = false)
            is VaultBackupFilesEvent.Download -> transfer(event.id, download = true)
            VaultBackupFilesEvent.CancelTransfer -> {
                workJob?.cancel()
                state.update { it.copy(transfer = null) }
                refresh()
            }
            is VaultBackupFilesEvent.RemoveRequested ->
                state.update { current -> current.copy(pendingRemoval = current.items.firstOrNull { it.entry.id == event.id }) }
            VaultBackupFilesEvent.RemoveDismissed -> state.update { it.copy(pendingRemoval = null) }
            VaultBackupFilesEvent.RemoveConfirmed -> remove()
        }
    }

    private fun refresh() {
        val userId = owner ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            getItems(userId).collect { result ->
                state.update {
                    when (result) {
                        is Resource.Loading -> it.copy(isLoading = it.items.isEmpty(), error = null)
                        is Resource.Success -> it.copy(isLoading = false, items = result.data.orEmpty(), error = null)
                        is Resource.Error -> it.copy(isLoading = false, error = result.message)
                    }
                }
            }
        }
    }

    private fun transfer(id: String, download: Boolean) {
        val userId = owner ?: return
        val current = state.value
        if (current.isBusy) return
        val item = current.items.firstOrNull { it.entry.id == id } ?: return
        state.update { it.copy(transfer = VaultTransfer(id, item.entry.name, download)) }
        workJob = viewModelScope.launch {
            transferItem(userId, id, restore = download).collect { result ->
                when (result) {
                    is VaultTransferState.Running ->
                        state.update { it.copy(transfer = it.transfer?.copy(bytes = result.bytes, total = result.total)) }
                    VaultTransferState.Finished -> {
                        state.update { it.copy(transfer = null) }
                        effects.send(
                            VaultBackupFilesEffect.ShowMessage(
                                when {
                                    download -> "\"${item.entry.name}\" baixado para este aparelho"
                                    item.state == VaultBackupState.OUTDATED -> "Backup de \"${item.entry.name}\" atualizado"
                                    else -> "\"${item.entry.name}\" enviado para a nuvem"
                                },
                            ),
                        )
                        refresh()
                    }
                    is VaultTransferState.Failed -> {
                        state.update { it.copy(transfer = null) }
                        effects.send(VaultBackupFilesEffect.ShowMessage(result.message))
                        refresh()
                    }
                }
            }
        }
    }

    private fun remove() {
        val userId = owner ?: return
        val item = state.value.pendingRemoval ?: return
        if (state.value.isBusy) return
        state.update { it.copy(pendingRemoval = null, isRemoving = true) }
        workJob = viewModelScope.launch {
            removeItem(userId, item.entry.id).collect { result ->
                when (result) {
                    is Resource.Loading -> Unit
                    is Resource.Success -> {
                        state.update { it.copy(isRemoving = false) }
                        effects.send(VaultBackupFilesEffect.ShowMessage("\"${item.entry.name}\" removido da nuvem"))
                        refresh()
                    }
                    is Resource.Error -> {
                        state.update { it.copy(isRemoving = false) }
                        effects.send(
                            VaultBackupFilesEffect.ShowMessage(result.message ?: "Não foi possível remover o item da nuvem"),
                        )
                        refresh()
                    }
                }
            }
        }
    }
}
