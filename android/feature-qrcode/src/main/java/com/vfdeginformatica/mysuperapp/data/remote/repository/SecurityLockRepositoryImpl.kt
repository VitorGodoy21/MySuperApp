package com.vfdeginformatica.mysuperapp.data.remote.repository

import com.vfdeginformatica.mysuperapp.data.local.datasource.CachedSecurityLock
import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockClock
import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockLocalStorage
import com.vfdeginformatica.mysuperapp.data.local.datasource.UserSessionSecureStorage
import com.vfdeginformatica.mysuperapp.data.remote.datasource.SecurityLockRemoteDao
import com.vfdeginformatica.mysuperapp.domain.model.SecurityLockStatus
import com.vfdeginformatica.mysuperapp.domain.model.SecurityUnlockResult
import com.vfdeginformatica.mysuperapp.domain.repository.SecurityLockRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * A tela segue sempre o estado guardado no aparelho; o servidor só o atualiza. Regras:
 * - bloqueio conhecido vale na hora e só o servidor (ou a senha aceita por ele) o desfaz;
 * - ao abrir o app ou entrar na conta, espera-se o servidor por [startupWaitMs] antes de mostrar
 *   qualquer coisa, para um bloqueio pedido com o app fechado não deixar o conteúdo aparecer;
 * - sem resposta, a liberação só vale se o servidor a confirmou há no máximo [maxUnverifiedMs] e o
 *   aparelho não foi reiniciado desde então. Um aparelho mantido sem rede deixa de abrir o app
 *   depois desse prazo; o prazo é medido por [clock], que mudar a data do aparelho não altera.
 */
class SecurityLockRepositoryImpl(
    private val remoteDao: SecurityLockRemoteDao,
    private val localStorage: SecurityLockLocalStorage,
    private val sessionStorage: UserSessionSecureStorage,
    private val clock: SecurityLockClock,
    private val startupWaitMs: Long = STARTUP_WAIT_MS,
    private val maxUnverifiedMs: Long = MAX_UNVERIFIED_MS,
    private val recheckMs: Long = RECHECK_MS,
) : SecurityLockRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(): Flow<SecurityLockStatus> =
        sessionStorage.sessionFlow
            .map { if (it.isLoggedIn) it.id else "" }
            .distinctUntilChanged()
            .flatMapLatest { uid ->
                if (uid.isBlank()) {
                    flowOf(SecurityLockStatus.UNLOCKED)
                } else {
                    channelFlow {
                        val waitingServer = MutableStateFlow(true)
                        val recheck = MutableStateFlow(0)
                        launch {
                            remoteDao.observe(uid).collect {
                                saveConfirmed(uid, it)
                                waitingServer.value = false
                            }
                        }
                        launch {
                            delay(startupWaitMs)
                            waitingServer.value = false
                        }
                        // O listener não avisa quando nada muda: a consulta periódica mantém a
                        // confirmação em dia e, sem rede, faz o prazo vencer com o app aberto.
                        launch {
                            while (true) {
                                delay(recheckMs)
                                refresh(uid)
                                recheck.value++
                            }
                        }
                        combine(localStorage.observe(uid), waitingServer, recheck) { cached, waiting, _ ->
                            statusOf(cached, waiting)
                        }.collect { send(it) }
                    }
                }
            }
            .distinctUntilChanged()

    private fun statusOf(cached: CachedSecurityLock?, waitingServer: Boolean): SecurityLockStatus = when {
        cached?.locked == true -> SecurityLockStatus.LOCKED
        waitingServer -> SecurityLockStatus.CHECKING
        cached != null && isRecent(cached) -> SecurityLockStatus.UNLOCKED
        else -> SecurityLockStatus.UNVERIFIED
    }

    /**
     * Depois de reiniciar o aparelho o tempo decorrido recomeça, então a confirmação anterior
     * deixa de valer e o app precisa falar com o servidor de novo.
     */
    private fun isRecent(cached: CachedSecurityLock): Boolean {
        val boot = clock.bootCount()
        if (boot < 0 || cached.bootCount != boot || cached.confirmedElapsed < 0) return false
        return clock.elapsedRealtime() - cached.confirmedElapsed in 0..maxUnverifiedMs
    }

    private suspend fun saveConfirmed(uid: String, locked: Boolean) =
        localStorage.saveConfirmed(uid, locked, clock.elapsedRealtime(), clock.bootCount())

    override suspend fun refresh(): Boolean {
        val uid = currentUid() ?: return false
        return refresh(uid)
    }

    private suspend fun refresh(uid: String): Boolean {
        val locked = remoteDao.fetch(uid) ?: return false
        saveConfirmed(uid, locked)
        return true
    }

    override suspend fun unlock(password: String): SecurityUnlockResult {
        val uid = currentUid() ?: return SecurityUnlockResult.Failed("Entre na sua conta novamente para desbloquear.")
        val result = remoteDao.verify(password)
        if (result == SecurityUnlockResult.Unlocked) saveConfirmed(uid, false)
        return result
    }

    private suspend fun currentUid(): String? =
        sessionStorage.getUserSession().takeIf { it.isLoggedIn && it.id.isNotBlank() }?.id

    private companion object {
        const val STARTUP_WAIT_MS = 4_000L
        const val MAX_UNVERIFIED_MS = 24L * 60 * 60 * 1000
        const val RECHECK_MS = 15L * 60 * 1000
    }
}
