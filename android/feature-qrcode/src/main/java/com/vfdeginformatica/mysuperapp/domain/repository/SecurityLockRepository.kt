package com.vfdeginformatica.mysuperapp.domain.repository

import com.vfdeginformatica.mysuperapp.domain.model.SecurityLockStatus
import com.vfdeginformatica.mysuperapp.domain.model.SecurityUnlockResult
import kotlinx.coroutines.flow.Flow

/** Bloqueio remoto do app, pedido pelo portal web e conferido no servidor. */
interface SecurityLockRepository {
    /**
     * Situação da conta logada. Acompanha o servidor enquanto é coletado. Um bloqueio conhecido
     * nunca cai por falta de rede; a liberação só vale enquanto o servidor a confirmou há pouco.
     */
    fun observe(): Flow<SecurityLockStatus>

    /** Consulta o servidor agora. @return `false` quando ele não respondeu. */
    suspend fun refresh(): Boolean

    suspend fun unlock(password: String): SecurityUnlockResult
}
