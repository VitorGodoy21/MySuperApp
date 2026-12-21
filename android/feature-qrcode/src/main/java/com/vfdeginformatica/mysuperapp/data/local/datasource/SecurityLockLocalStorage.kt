package com.vfdeginformatica.mysuperapp.data.local.datasource

import kotlinx.coroutines.flow.Flow

/**
 * [confirmedElapsed] e [bootCount] dizem quando o servidor confirmou o estado pela última vez, no
 * tempo de [SecurityLockClock] (-1 = nunca). Não é data e hora: essas o usuário pode ajustar.
 */
data class CachedSecurityLock(val locked: Boolean, val confirmedElapsed: Long = -1, val bootCount: Int = -1)

/** Último estado conhecido do bloqueio remoto, por conta. Vale também sem conexão. */
interface SecurityLockLocalStorage {
    /** `null` enquanto o aparelho nunca soube o estado desta conta. */
    fun observe(uid: String): Flow<CachedSecurityLock?>

    /** Estado que o servidor acabou de confirmar. */
    suspend fun saveConfirmed(uid: String, locked: Boolean, confirmedElapsed: Long, bootCount: Int)

    /** Push de bloqueio: trava sem contar como confirmação do servidor. */
    suspend fun markLocked(uid: String)
}
