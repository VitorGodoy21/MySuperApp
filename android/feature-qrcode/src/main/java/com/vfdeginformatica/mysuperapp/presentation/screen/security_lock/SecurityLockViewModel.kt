package com.vfdeginformatica.mysuperapp.presentation.screen.security_lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.SecurityUnlockResult
import com.vfdeginformatica.mysuperapp.domain.use_case.login.LogoutUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.security_lock.RefreshSecurityLockUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.security_lock.UnlockSecurityLockUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.contract.SecurityLockEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.contract.SecurityLockEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.contract.SecurityLockUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Tela do bloqueio remoto. A senha é conferida no servidor; quando ele aceita, o estado guardado
 * muda e a tela some sozinha (quem decide mostrar é quem observa o bloqueio).
 */
@HiltViewModel
class SecurityLockViewModel @Inject constructor(
    private val unlock: UnlockSecurityLockUseCase,
    private val refresh: RefreshSecurityLockUseCase,
    private val logout: LogoutUseCase,
) : ViewModel() {
    private val state = MutableStateFlow(SecurityLockUiState())
    val uiState = state.asStateFlow()

    private val effects = Channel<SecurityLockEffect>(Channel.BUFFERED)
    val effect = effects.receiveAsFlow()

    private var waitJob: Job? = null

    fun onEvent(event: SecurityLockEvent) {
        when (event) {
            is SecurityLockEvent.PasswordChanged ->
                state.update { it.copy(password = event.value.take(MAX_PASSWORD_LENGTH)) }
            SecurityLockEvent.Submit -> submit()
            SecurityLockEvent.Retry -> retry()
            SecurityLockEvent.SignOut -> signOut()
        }
    }

    private fun submit() {
        val current = state.value
        if (!current.canSubmit) return
        state.update { it.copy(isChecking = true, message = null) }
        viewModelScope.launch {
            val result = unlock(current.password)
            // A senha digitada nunca fica na tela depois de uma tentativa.
            state.update { it.copy(isChecking = false, password = "") }
            when (result) {
                SecurityUnlockResult.Unlocked -> Unit
                is SecurityUnlockResult.WrongPassword -> state.update {
                    it.copy(
                        message = when (result.remainingAttempts) {
                            0 -> "Senha incorreta."
                            1 -> "Senha incorreta. Resta 1 tentativa antes de uma espera."
                            else -> "Senha incorreta. Restam ${result.remainingAttempts} tentativas antes de uma espera."
                        },
                    )
                }
                is SecurityUnlockResult.TooManyAttempts -> startWait(result.retryAfterSeconds)
                SecurityUnlockResult.NoPassword -> state.update {
                    it.copy(portalOnly = true, message = "Este bloqueio não tem senha cadastrada. Libere pelo portal web.")
                }
                is SecurityUnlockResult.Failed -> state.update { it.copy(message = result.message) }
            }
        }
    }

    private fun retry() {
        if (state.value.isChecking || state.value.isSigningOut) return
        state.update { it.copy(isChecking = true, message = null) }
        viewModelScope.launch {
            val answered = refresh()
            state.update {
                it.copy(isChecking = false, message = "Ainda sem resposta do servidor. Verifique a internet.".takeUnless { answered })
            }
        }
    }

    private fun startWait(seconds: Int) {
        waitJob?.cancel()
        state.update { it.copy(waitSeconds = seconds, message = "Muitas tentativas erradas.") }
        waitJob = viewModelScope.launch {
            while (state.value.waitSeconds > 0) {
                delay(1_000)
                state.update { it.copy(waitSeconds = (it.waitSeconds - 1).coerceAtLeast(0)) }
            }
            state.update { it.copy(message = null) }
        }
    }

    private fun signOut() {
        if (state.value.isSigningOut || state.value.isChecking) return
        state.update { it.copy(isSigningOut = true) }
        viewModelScope.launch {
            logout().collect { result ->
                when (result) {
                    is Resource.Loading -> Unit
                    is Resource.Success -> {
                        state.value = SecurityLockUiState()
                        effects.send(SecurityLockEffect.SignedOut)
                    }
                    is Resource.Error ->
                        state.update { it.copy(isSigningOut = false, message = result.message ?: "Não foi possível sair da conta.") }
                }
            }
        }
    }

    private companion object {
        const val MAX_PASSWORD_LENGTH = 64
    }
}
