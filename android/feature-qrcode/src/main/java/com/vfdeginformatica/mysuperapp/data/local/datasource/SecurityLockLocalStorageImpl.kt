package com.vfdeginformatica.mysuperapp.data.local.datasource

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.securityLockDataStore by preferencesDataStore(name = "security_lock")

class SecurityLockLocalStorageImpl(
    private val context: Context
) : SecurityLockLocalStorage {

    // Chaves por uid: o bloqueio de uma conta não trava nem libera outra.
    private fun lockedKey(uid: String) = booleanPreferencesKey("${uid}_locked")
    private fun elapsedKey(uid: String) = longPreferencesKey("${uid}_confirmedElapsed")
    private fun bootKey(uid: String) = intPreferencesKey("${uid}_bootCount")

    override fun observe(uid: String): Flow<CachedSecurityLock?> =
        context.securityLockDataStore.data.map { preferences ->
            preferences[lockedKey(uid)]?.let {
                CachedSecurityLock(it, preferences[elapsedKey(uid)] ?: -1L, preferences[bootKey(uid)] ?: -1)
            }
        }.distinctUntilChanged()

    override suspend fun saveConfirmed(uid: String, locked: Boolean, confirmedElapsed: Long, bootCount: Int) {
        context.securityLockDataStore.edit {
            it[lockedKey(uid)] = locked
            it[elapsedKey(uid)] = confirmedElapsed
            it[bootKey(uid)] = bootCount
        }
    }

    override suspend fun markLocked(uid: String) {
        context.securityLockDataStore.edit { it[lockedKey(uid)] = true }
    }
}
