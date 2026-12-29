package com.vfdeginformatica.mysuperapp.data.remote.datasource

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.data.remote.dto.TransactionTemplateDto
import kotlinx.coroutines.tasks.await

interface TransactionTemplateDao {
    suspend fun getTemplates(): Resource<List<TransactionTemplateDto>>
    suspend fun addTemplate(template: TransactionTemplateDto): Resource<String>
    suspend fun deleteTemplate(id: String): Resource<Unit>
}

class TransactionTemplateDaoImpl(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : TransactionTemplateDao {

    private fun currentUserId(): String? = auth.currentUser?.uid?.takeIf { it.isNotBlank() }

    private fun collection() = db.collection(COLLECTION)

    override suspend fun getTemplates(): Resource<List<TransactionTemplateDto>> {
        return try {
            val userId = currentUserId() ?: return Resource.Success(emptyList())
            val snap = collection().whereEqualTo("userId", userId).get().await()
            Resource.Success(
                snap.documents.mapNotNull { doc ->
                    runCatching { doc.toObject(TransactionTemplateDto::class.java) }.getOrNull()
                }
            )
        } catch (e: Exception) {
            Log.e("Firebase", "Erro ao buscar gastos comuns", e)
            Resource.Error(e.message ?: "Erro inesperado ao buscar gastos comuns")
        }
    }

    override suspend fun addTemplate(template: TransactionTemplateDto): Resource<String> {
        return try {
            val userId = checkNotNull(currentUserId()) { "Entre na sua conta para salvar gastos comuns" }
            val ref = collection().add(
                mapOf(
                    "userId" to userId,
                    "title" to template.title,
                    "transactionType" to template.transactionType,
                    "category" to template.category,
                    "cardId" to template.cardId,
                    "paymentMethod" to template.paymentMethod,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Resource.Success(ref.id)
        } catch (e: Exception) {
            Log.e("Firebase", "Erro ao salvar gasto comum", e)
            Resource.Error(e.message ?: "Erro inesperado ao salvar gasto comum")
        }
    }

    override suspend fun deleteTemplate(id: String): Resource<Unit> {
        return try {
            collection().document(id).delete().await()
            Resource.Success(Unit)
        } catch (e: Exception) {
            Log.e("Firebase", "Erro ao remover gasto comum", e)
            Resource.Error(e.message ?: "Erro inesperado ao remover gasto comum")
        }
    }

    private companion object {
        const val COLLECTION = "transaction_templates"
    }
}
