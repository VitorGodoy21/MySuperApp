package com.vfdeginformatica.mysuperapp.notification

import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockLocalStorage
import com.vfdeginformatica.mysuperapp.data.local.datasource.UserSessionSecureStorage
import javax.inject.Inject

/**
 * Push de bloqueio remoto (`type = security_lock`, só dados): guarda o estado travado da conta
 * logada, para o app já abrir bloqueado mesmo antes de falar com o servidor. Um push só trava;
 * quem libera é sempre o servidor.
 */
class SecurityLockPushHandler @Inject constructor(
    private val localStorage: SecurityLockLocalStorage,
    private val sessionStorage: UserSessionSecureStorage,
) {
    suspend fun onLockRequested() {
        val session = sessionStorage.getUserSession()
        if (session.isLoggedIn && session.id.isNotBlank()) localStorage.markLocked(session.id)
    }

    companion object {
        const val PUSH_TYPE = "security_lock"
    }
}
