package com.vfdeginformatica.mysuperapp.data.remote.datasource

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.vfdeginformatica.mysuperapp.domain.model.SecurityUnlockResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class SecurityLockRemoteDaoImpl(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val functions: FirebaseFunctions,
) : SecurityLockRemoteDao {

    override fun observe(uid: String): Flow<Boolean> = callbackFlow {
        val registration = db.collection(USERS).document(uid).collection(SECURITY).document(LOCK)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "observe: ${error.message}")
                    return@addSnapshotListener
                }
                // A cópia em cache pode ser anterior ao bloqueio: só o que veio do servidor conta.
                if (snapshot == null || snapshot.metadata.isFromCache) return@addSnapshotListener
                trySend(snapshot.getBoolean(FIELD_LOCKED) == true)
            }
        awaitClose { registration.remove() }
    }

    override suspend fun fetch(uid: String): Boolean? = try {
        db.collection(USERS).document(uid).collection(SECURITY).document(LOCK)
            .get(Source.SERVER).await().getBoolean(FIELD_LOCKED) == true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "fetch failed: ${e.javaClass.simpleName}")
        null
    }

    override suspend fun verify(password: String): SecurityUnlockResult {
        if (auth.currentUser == null) return SecurityUnlockResult.Failed("Entre na sua conta novamente para desbloquear.")
        return try {
            val data = functions.getHttpsCallable(VERIFY).call(mapOf("password" to password)).await().data as? Map<*, *>
            parseVerifyResponse(data)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFunctionsException) {
            Log.w(TAG, "verify failed: ${e.code}")
            SecurityUnlockResult.Failed(
                when (e.code) {
                    FirebaseFunctionsException.Code.UNAUTHENTICATED -> "Entre na sua conta novamente para desbloquear."
                    FirebaseFunctionsException.Code.NOT_FOUND -> "O desbloqueio não está disponível neste ambiente."
                    else -> NO_CONNECTION
                },
            )
        } catch (e: Exception) {
            Log.w(TAG, "verify failed: ${e.javaClass.simpleName}")
            SecurityUnlockResult.Failed(NO_CONNECTION)
        }
    }

    companion object {
        private const val TAG = "SecurityLockRemoteDao"
        private const val USERS = "users"
        private const val SECURITY = "security"
        private const val LOCK = "lock"
        private const val FIELD_LOCKED = "locked"
        private const val VERIFY = "securityLockVerify"
        const val NO_CONNECTION = "Não foi possível falar com o servidor. Conecte-se à internet para desbloquear."

        /** Resposta de `securityLockVerify`; qualquer coisa fora do formato esperado mantém o bloqueio. */
        fun parseVerifyResponse(data: Map<*, *>?): SecurityUnlockResult {
            if (data == null) return SecurityUnlockResult.Failed(NO_CONNECTION)
            if (data["ok"] == true) return SecurityUnlockResult.Unlocked
            val retryAfter = (data["retryAfterSeconds"] as? Number)?.toInt() ?: 0
            return when (data["code"]) {
                "WRONG_PASSWORD" ->
                    SecurityUnlockResult.WrongPassword(((data["remainingAttempts"] as? Number)?.toInt() ?: 0).coerceAtLeast(0))
                "TOO_MANY_ATTEMPTS" -> SecurityUnlockResult.TooManyAttempts(retryAfter.coerceAtLeast(1))
                "NO_PASSWORD" -> SecurityUnlockResult.NoPassword
                else -> SecurityUnlockResult.Failed(NO_CONNECTION)
            }
        }
    }
}
