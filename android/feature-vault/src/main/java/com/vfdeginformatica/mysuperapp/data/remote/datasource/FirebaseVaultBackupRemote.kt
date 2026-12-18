package com.vfdeginformatica.mysuperapp.data.remote.datasource

import android.net.Uri
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.StorageReference
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupRemote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.io.File

/**
 * Conteúdo dos itens escolhidos para backup em `vault_backup/{uid}/{contentId}.bin`.
 * Só recebe arquivos já cifrados no aparelho com a chave de recuperação.
 */
class FirebaseVaultBackupRemote(private val storage: FirebaseStorage) : VaultBackupRemote {

    private fun folder(userId: String): StorageReference = storage.reference.child("vault_backup").child(userId)
    private fun item(userId: String, contentId: String): StorageReference = folder(userId).child("$contentId.bin")

    override suspend fun upload(userId: String, contentId: String, source: File, onProgress: (Long, Long) -> Unit) =
        guarded {
            val metadata = StorageMetadata.Builder().setContentType("application/octet-stream").build()
            val task = item(userId, contentId).putFile(Uri.fromFile(source), metadata)
            task.addOnProgressListener { onProgress(it.bytesTransferred, it.totalByteCount) }
            try {
                task.await()
            } catch (e: CancellationException) {
                task.cancel()
                throw e
            }
            Unit
        }

    override suspend fun download(userId: String, contentId: String, target: File, onProgress: (Long, Long) -> Unit) =
        guarded {
            val task = item(userId, contentId).getFile(target)
            task.addOnProgressListener { onProgress(it.bytesTransferred, it.totalByteCount) }
            try {
                task.await()
            } catch (e: CancellationException) {
                task.cancel()
                throw e
            }
            Unit
        }

    override suspend fun delete(userId: String, contentId: String) = guarded {
        try {
            item(userId, contentId).delete().await()
        } catch (e: StorageException) {
            if (e.errorCode != StorageException.ERROR_OBJECT_NOT_FOUND) throw e
        }
        Unit
    }

    override suspend fun deleteAll(userId: String) = guarded {
        folder(userId).listAll().await().items.forEach { reference ->
            try {
                reference.delete().await()
            } catch (e: StorageException) {
                if (e.errorCode != StorageException.ERROR_OBJECT_NOT_FOUND) throw e
            }
        }
    }

    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: StorageException) {
        throw IllegalStateException(
            when (e.errorCode) {
                StorageException.ERROR_RETRY_LIMIT_EXCEEDED ->
                    "Sem conexão com o servidor. Tente novamente quando estiver online."
                StorageException.ERROR_NOT_AUTHORIZED, StorageException.ERROR_NOT_AUTHENTICATED ->
                    "O servidor recusou o acesso ao backup de arquivos. Verifique se as regras do Storage foram publicadas."
                StorageException.ERROR_BUCKET_NOT_FOUND, StorageException.ERROR_PROJECT_NOT_FOUND ->
                    "O armazenamento de arquivos não está ativado neste projeto"
                StorageException.ERROR_QUOTA_EXCEEDED -> "O limite de armazenamento do servidor foi atingido"
                StorageException.ERROR_OBJECT_NOT_FOUND -> "O conteúdo deste item não foi encontrado no backup"
                else -> "Não foi possível acessar o backup de arquivos na nuvem"
            },
            e,
        )
    }
}
