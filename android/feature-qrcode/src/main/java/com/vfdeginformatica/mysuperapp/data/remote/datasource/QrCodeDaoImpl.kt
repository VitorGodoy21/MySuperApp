package com.vfdeginformatica.mysuperapp.data.remote.datasource

import android.util.Log
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.vfdeginformatica.mysuperapp.data.remote.dto.MuralCommentDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.QrCodeDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class QrCodeDaoImpl(
    private val db: FirebaseFirestore,
    private val appCheck: FirebaseAppCheck,
    private val auth: FirebaseAuth
) : QrCodeDao {

    companion object {
        private const val TAG = "QrCodeDaoImpl"
        private const val COLLECTION = "qrcodes"
        private const val STATIC_URL_BASE = "https://baila.space/qr/?id="
        private const val DELETE_BATCH_SIZE = 400L
    }

    override suspend fun getQrCodes(): List<QrCodeDto>? {
        val userId = auth.currentUser?.uid
        if (userId.isNullOrEmpty()) {
            Log.w(TAG, "getQrCodes: usuário não autenticado, retornando lista vazia")
            return emptyList()
        }
        return try {
            val snap = db.collection(COLLECTION)
                .whereEqualTo("userId", userId)
                .get().await()
            Log.d(
                TAG,
                "getQrCodes: ${snap.documents.size} documentos encontrados para userId=$userId"
            )

            val result = snap.documents.mapNotNull { doc ->
                try {
                    doc.toObject(QrCodeDto::class.java).also {
                        if (it == null) Log.w(TAG, "toObject retornou null para doc: ${doc.id}")
                        else Log.d(TAG, "Doc mapeado: id=${it.id}, redirectUrl=${it.redirectUrl}")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Erro ao mapear doc ${doc.id}: ${e.message}", e)
                    null
                }
            }

            Log.d(TAG, "getQrCodes: ${result.size} QR Codes mapeados com sucesso")
            result
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao buscar QR Codes: ${e.message}", e)
            null
        }
    }

    override suspend fun getQrCode(id: String): QrCodeDto? {
        return getQrCode(id, Source.DEFAULT)
    }

    override suspend fun getQrCodeForDeletion(id: String): QrCodeDto? {
        return getQrCode(id, Source.SERVER)
    }

    private suspend fun getQrCode(id: String, source: Source): QrCodeDto? {
        val userId = auth.currentUser?.uid
        if (userId.isNullOrEmpty() || id.isBlank()) return null
        return try {
            val doc = db.collection(COLLECTION).document(id).get(source).await()
            val dto = doc.toObject(QrCodeDto::class.java)
            if (dto == null || dto.userId != userId) {
                Log.w(TAG, "getQrCode: QR $id inexistente ou não pertence ao usuário")
                null
            } else {
                dto
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao buscar QR Code $id: ${e.message}", e)
            null
        }
    }

    override suspend fun createQrCode(qrCodeDto: QrCodeDto): QrCodeDto? {
        val userId = auth.currentUser?.uid
        if (userId.isNullOrEmpty()) {
            Log.w(TAG, "createQrCode: usuário não autenticado")
            return null
        }

        return try {
            val ref = db.collection(COLLECTION).document()
            val newQrCode = qrCodeDto.copy(
                id = ref.id,
                staticUrl = "$STATIC_URL_BASE${ref.id}",
                userId = userId
            )
            ref.set(newQrCode).await()
            Log.d(TAG, "createQrCode: QR Code ${ref.id} criado com sucesso para userId=$userId")
            newQrCode
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao criar QR Code: ${e.message}", e)
            null
        }
    }

    override suspend fun updateQrCode(id: String, qrCodeDto: QrCodeDto): Boolean {
        return try {
            db.collection(COLLECTION).document(id).set(qrCodeDto).await()
            Log.d(TAG, "updateQrCode: QR Code $id atualizado com sucesso")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao atualizar QR Code $id: ${e.message}", e)
            false
        }
    }

    override suspend fun deleteComments(qrCodeId: String): Boolean =
        deleteSubcollection(qrCodeId, "comments")

    // Os locais manuais das leituras só fazem sentido junto com os acessos: saem na mesma etapa.
    override suspend fun deleteAccessLogs(qrCodeId: String): Boolean =
        deleteSubcollection(qrCodeId, "access_logs") && deleteSubcollection(qrCodeId, ScanLocationDaoImpl.COLLECTION)

    private suspend fun deleteSubcollection(qrCodeId: String, name: String): Boolean {
        return try {
            val collection = db.collection(COLLECTION).document(qrCodeId).collection(name)
            while (true) {
                val documents = collection.limit(DELETE_BATCH_SIZE).get(Source.SERVER).await().documents
                if (documents.isEmpty()) break
                val batch = db.batch()
                documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao excluir $name do QR Code $qrCodeId", e)
            false
        }
    }

    override suspend fun deleteQrCode(id: String): Boolean {
        return try {
            db.collection(COLLECTION).document(id).delete().await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao excluir QR Code $id", e)
            false
        }
    }

    override suspend fun getComments(qrCodeId: String): List<MuralCommentDto>? {
        return try {
            val snap = db.collection(COLLECTION).document(qrCodeId)
                .collection("comments")
                .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .get().await()
            val comments = snap.documents.mapNotNull { doc ->
                doc.toObject(MuralCommentDto::class.java)
            }
            Log.d(TAG, "getComments: ${comments.size} comentários encontrados para $qrCodeId")
            comments
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao buscar comentários do QrCode $qrCodeId: ${e.message}", e)
            null
        }
    }

    override suspend fun deleteComment(qrCodeId: String, commentId: String): Boolean {
        return try {
            db.collection(COLLECTION).document(qrCodeId)
                .collection("comments").document(commentId)
                .delete().await()
            Log.d(TAG, "deleteComment: Comentário $commentId removido do QrCode $qrCodeId")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao deletar comentário $commentId do QrCode $qrCodeId: ${e.message}", e)
            false
        }
    }

    override suspend fun addComment(qrCodeId: String, comment: MuralCommentDto): Boolean {
        return try {
            // Obtém o token do App Check (Play Integrity em produção, debug token em dev)
            // forceRefresh = false usa o token em cache quando ainda válido
            val appCheckToken = try {
                appCheck.getAppCheckToken(false).await().token
            } catch (e: Exception) {
                Log.w(TAG, "Não foi possível obter o App Check token: ${e.message}")
                ""
            }

            val ref = db.collection(COLLECTION).document(qrCodeId)
                .collection("comments").document()
            val withIdAndToken = comment.copy(id = ref.id)
            ref.set(withIdAndToken).await()
            Log.d(
                TAG,
                "addComment: Comentário adicionado ao QrCode $qrCodeId (token presente: ${appCheckToken.isNotEmpty()})"
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao adicionar comentário ao QrCode $qrCodeId: ${e.message}", e)
            false
        }
    }
}
