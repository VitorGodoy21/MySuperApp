package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.VaultRecoveryKey
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.ConnectVaultSyncUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.DisableVaultSyncUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.EnableVaultSyncUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.GetVaultSyncStatusUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.RevealVaultRecoveryKeyUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.vault.SyncVaultPasswordsUseCase
import com.vfdeginformatica.mysuperapp.presentation.common.availabilityFor
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract.VaultPasswordSyncEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract.VaultPasswordSyncEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.contract.VaultPasswordSyncUiState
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
class VaultPasswordSyncViewModel @Inject constructor(
    private val repository: VaultRepository,
    private val getStatus: GetVaultSyncStatusUseCase,
    private val enableSync: EnableVaultSyncUseCase,
    private val connectSync: ConnectVaultSyncUseCase,
    private val syncPasswords: SyncVaultPasswordsUseCase,
    private val revealKey: RevealVaultRecoveryKeyUseCase,
    private val disableSync: DisableVaultSyncUseCase,
) : ViewModel() {
    private val owner: String? = repository.currentUserId()

    private val state = MutableStateFlow(VaultPasswordSyncUiState())
    val uiState = state.asStateFlow()

    private val effects = Channel<VaultPasswordSyncEffect>(Channel.BUFFERED)
    val effect = effects.receiveAsFlow()

    private var loadJob: Job? = null
    private var workJob: Job? = null

    init {
        viewModelScope.launch {
            repository.availabilityFor(owner).collect { available ->
                if (!available) {
                    loadJob?.cancel()
                    workJob?.cancel()
                    // Chaves exibidas ou digitadas não ficam na tela de um cofre fechado.
                    state.value = VaultPasswordSyncUiState(isLoading = false)
                    effects.send(VaultPasswordSyncEffect.NavigateUp)
                }
            }
        }
        refresh()
    }

    fun onEvent(event: VaultPasswordSyncEvent) {
        when (event) {
            VaultPasswordSyncEvent.Refresh -> refresh()
            VaultPasswordSyncEvent.EnableRequested -> state.update {
                it.copy(newKey = VaultRecoveryKey.encode(VaultRecoveryKey.generate()), confirmation = "")
            }
            is VaultPasswordSyncEvent.ConfirmationChanged -> state.update { it.copy(confirmation = event.value.take(8)) }
            VaultPasswordSyncEvent.EnableCancelled -> state.update { it.copy(newKey = null, confirmation = "") }
            VaultPasswordSyncEvent.EnableConfirmed -> enable()
            VaultPasswordSyncEvent.ConnectRequested -> state.update { it.copy(keyInput = "") }
            is VaultPasswordSyncEvent.KeyInputChanged -> state.update { it.copy(keyInput = event.value.take(100)) }
            VaultPasswordSyncEvent.ConnectCancelled -> state.update { it.copy(keyInput = null) }
            VaultPasswordSyncEvent.ConnectConfirmed -> connect()
            VaultPasswordSyncEvent.SyncNow -> owner?.let { launchWork(syncPasswords(it), "Senhas sincronizadas") }
            is VaultPasswordSyncEvent.RevealKey -> reveal(event.activity)
            VaultPasswordSyncEvent.HideKey -> state.update { it.copy(revealedKey = null) }
            is VaultPasswordSyncEvent.DisableRequested -> state.update { it.copy(disableWithRemote = event.deleteRemote) }
            VaultPasswordSyncEvent.DisableDismissed -> state.update { it.copy(disableWithRemote = null) }
            VaultPasswordSyncEvent.DisableConfirmed -> disable()
        }
    }

    private fun refresh() {
        val userId = owner ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            getStatus(userId, checkRemote = true).collect { result ->
                state.update {
                    when (result) {
                        is Resource.Loading -> it.copy(isLoading = it.status == null, error = null)
                        is Resource.Success -> {
                            // Com o backup já ativado, diálogos de ativar/conectar não fazem mais sentido.
                            val enabled = result.data?.isEnabled == true
                            it.copy(
                                isLoading = false, status = result.data, error = null,
                                newKey = if (enabled) null else it.newKey,
                                confirmation = if (enabled) "" else it.confirmation,
                                keyInput = if (enabled) null else it.keyInput,
                            )
                        }
                        is Resource.Error -> it.copy(isLoading = false, error = result.message)
                    }
                }
            }
        }
    }

    private fun enable() {
        val userId = owner ?: return
        val current = state.value
        val key = current.newKey ?: return
        if (!current.canConfirmNewKey) return
        launchWork(enableSync(userId, key), "Backup na nuvem ativado") {
            state.update { it.copy(newKey = null, confirmation = "") }
        }
    }

    private fun connect() {
        val userId = owner ?: return
        val key = state.value.keyInput?.takeIf { it.isNotBlank() } ?: return
        launchWork(connectSync(userId, key), "Aparelho conectado ao backup") { state.update { it.copy(keyInput = null) } }
    }

    private fun disable() {
        val userId = owner ?: return
        val deleteRemote = state.value.disableWithRemote ?: return
        state.update { it.copy(disableWithRemote = null, revealedKey = null) }
        launchWork(
            disableSync(userId, deleteRemote),
            if (deleteRemote) "Backup apagado da nuvem" else "Backup desativado neste aparelho",
        )
    }

    private fun reveal(activity: FragmentActivity?) {
        val userId = owner ?: return
        if (state.value.isWorking) return
        workJob = viewModelScope.launch {
            revealKey(userId, activity).collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isWorking = true) }
                    is Resource.Success -> state.update { it.copy(isWorking = false, revealedKey = result.data) }
                    is Resource.Error -> fail(result.message)
                }
            }
        }
    }

    private fun <T> launchWork(operation: Flow<Resource<T>>, successMessage: String, onSuccess: () -> Unit = {}) {
        if (state.value.isWorking) return
        workJob = viewModelScope.launch {
            operation.collect { result ->
                when (result) {
                    is Resource.Loading -> state.update { it.copy(isWorking = true) }
                    is Resource.Success -> {
                        state.update { it.copy(isWorking = false) }
                        onSuccess()
                        effects.send(VaultPasswordSyncEffect.ShowMessage(successMessage))
                        refresh()
                    }
                    is Resource.Error -> {
                        fail(result.message)
                        // Uma ativação pode ter ficado gravada no aparelho mesmo sem conseguir enviar.
                        refresh()
                    }
                }
            }
        }
    }

    private suspend fun fail(message: String?) {
        state.update { it.copy(isWorking = false) }
        effects.send(VaultPasswordSyncEffect.ShowMessage(message ?: "Não foi possível concluir a operação"))
    }
}
