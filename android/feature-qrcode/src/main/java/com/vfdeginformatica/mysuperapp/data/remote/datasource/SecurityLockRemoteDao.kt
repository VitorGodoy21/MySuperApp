package com.vfdeginformatica.mysuperapp.data.remote.datasource

import com.vfdeginformatica.mysuperapp.domain.model.SecurityUnlockResult
import kotlinx.coroutines.flow.Flow

interface SecurityLockRemoteDao {
    /**
     * Estado do bloqueio confirmado pelo servidor. Não emite nada enquanto só houver cópia local
     * ou erro: quem decide nesse meio-tempo é o último estado guardado no aparelho.
     */
    fun observe(uid: String): Flow<Boolean>

    /** Consulta o servidor agora. `null` quando ele não respondeu (sem rede, sem permissão). */
    suspend fun fetch(uid: String): Boolean?

    suspend fun verify(password: String): SecurityUnlockResult
}
