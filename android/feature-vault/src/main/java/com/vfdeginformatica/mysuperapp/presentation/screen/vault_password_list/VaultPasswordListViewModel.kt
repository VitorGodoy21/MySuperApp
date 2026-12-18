package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultPasswordsUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultSyncStatusUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.SyncVaultPasswordsUseCase
import com.vfdeginformatica.mysuperapp.presentation.common.availabilityFor
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultPasswordListEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultPasswordListEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultPasswordListUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultSyncBadge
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
class VaultPasswordListViewModel @Inject constructor(
    private val repository: VaultRepository,
    private val getPasswords: GetVaultPasswordsUseCase,
    private val getSyncStatus: GetVaultSyncStatusUseCase,
    private val syncPasswords: SyncVaultPasswordsUseCase,
) : ViewModel() {
    private val owner: String? = repository.currentUserId()

    private val state = MutableStateFlow(VaultPasswordListUiState())
    val uiState = state.asStateFlow()

    private val effects = Channel<VaultPasswordListEffect>(Channel.BUFFERED)
    val effect = effects.receiveAsFlow()

    private var loadJob: Job? = null
    private var lastSyncError: String? = null

    init {
        viewModelScope.launch {
            repository.availabilityFor(owner).collect { available ->
                if (!available) {
                    loadJob?.cancel()
                    // Estado em vez de efeito: com outra tela por cima, um "voltar" pendente
                    // fecharia esta lista só depois de o cofre já ter sido reaberto.
                    state.value = VaultPasswordListUiState(isLoading = false, isClosed = true)
                } else if (state.value.isClosed) {
                    state.update { it.copy(isClosed = false, isLoading = true) }
                    refresh()
                }
            }
        }
        refresh()
    }

    fun onEvent(event: VaultPasswordListEvent) {
        when (event) {
            VaultPasswordListEvent.Refresh -> refresh()
            is VaultPasswordListEvent.QueryChanged -> state.update { it.copy(query = event.value) }
        }
    }

    /** Mostra o que está no aparelho e, com o backup ativado, sincroniza e recarrega. */
    private fun refresh() {
        val userId = owner ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            load(userId)
            var enabled = false
            getSyncStatus(userId, checkRemote = false).collect { result ->
                if (result is Resource.Success) {
                    val status = result.data ?: return@collect
                    enabled = status.isEnabled
                    state.update {
                        it.copy(
                            sync = when {
                                !status.isEnabled -> VaultSyncBadge.OFF
                                status.hasPendingChanges -> VaultSyncBadge.PENDING
                                else -> VaultSyncBadge.SYNCED
                            },
                        )
                    }
                }
            }
            if (!enabled) return@launch
            syncPasswords(userId).collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(sync = VaultSyncBadge.SYNCING) }
                    is Resource.Success -> {
                        lastSyncError = null
                        state.update { it.copy(sync = VaultSyncBadge.SYNCED) }
                        load(userId)
                    }
                    is Resource.Error -> {
                        state.update { it.copy(sync = VaultSyncBadge.FAILED) }
                        // A mesma falha (ex.: sem conexão) não é repetida a cada volta à tela.
                        if (result.message != lastSyncError) {
                            lastSyncError = result.message
                            effects.send(
                                VaultPasswordListEffect.ShowMessage(result.message ?: "Não foi possível sincronizar as senhas"),
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun load(userId: String) {
        getPasswords(userId).collect { result ->
            state.update {
                when (result) {
                    is Resource.Loading -> it.copy(isLoading = it.passwords.isEmpty(), error = null)
                    is Resource.Success -> it.copy(isLoading = false, passwords = result.data.orEmpty(), error = null)
                    is Resource.Error -> it.copy(isLoading = false, error = result.message)
                }
            }
        }
    }
}
