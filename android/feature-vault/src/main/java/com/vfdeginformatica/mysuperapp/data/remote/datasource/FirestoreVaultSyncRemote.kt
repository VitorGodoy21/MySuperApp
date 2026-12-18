package com.vfdeginformatica.mysuperapp.data.remote.datasource

import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRemoteSnapshot
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSyncRemote
import kotlinx.coroutines.tasks.await

/**
 * Backup das senhas em `users/{uid}/vault_sync/passwords`. O servidor recebe apenas `ciphertext`,
 * já cifrado no aparelho com a chave de recuperação, e nunca a chave.
 */
class FirestoreVaultSyncRemote(private val db: FirebaseFirestore) : VaultSyncRemote {

    private fun document(userId: String): DocumentReference =
        db.collection("users").document(userId).collection("vault_sync").document("passwords")

    override suspend fun read(userId: String): VaultRemoteSnapshot? = guarded {
        val snapshot = document(userId).get(Source.SERVER).await()
        if (!snapshot.exists()) return@guarded null
        VaultRemoteSnapshot(
            revision = snapshot.getLong(REVISION) ?: error(INVALID),
            ciphertext = snapshot.getBlob(CIPHERTEXT)?.toBytes() ?: error(INVALID),
        )
    }

    override suspend fun write(userId: String, expectedRevision: Long, ciphertext: ByteArray): Boolean = guarded {
        val reference = document(userId)
        db.runTransaction { transaction ->
            val current = transaction.get(reference)
            val revision = if (current.exists()) current.getLong(REVISION) ?: -1L else 0L
            if (revision != expectedRevision) {
                false
            } else {
                transaction.set(
                    reference,
                    mapOf(
                        "schema" to SCHEMA,
                        REVISION to expectedRevision + 1,
                        CIPHERTEXT to Blob.fromBytes(ciphertext),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                true
            }
        }.await()
    }

    // Em transação para falhar sem conexão, em vez de ficar na fila de gravações offline.
    override suspend fun delete(userId: String) = guarded {
        val reference = document(userId)
        db.runTransaction { transaction -> transaction.delete(reference) }.await()
        Unit
    }

    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: FirebaseFirestoreException) {
        throw IllegalStateException(
            when (e.code) {
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Sem conexão com o servidor. Tente novamente quando estiver online."
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "O servidor recusou o acesso ao backup. Verifique se as regras do Firestore foram publicadas."
                else -> "Não foi possível acessar o backup na nuvem"
            },
            e,
        )
    }

    private companion object {
        const val SCHEMA = 1L
        const val REVISION = "revision"
        const val CIPHERTEXT = "ciphertext"
        const val INVALID = "O backup na nuvem está em um formato inválido"
    }
}
