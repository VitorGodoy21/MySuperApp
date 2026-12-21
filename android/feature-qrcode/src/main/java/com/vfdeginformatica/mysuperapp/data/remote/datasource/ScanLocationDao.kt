package com.vfdeginformatica.mysuperapp.data.remote.datasource

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.vfdeginformatica.mysuperapp.data.remote.dto.ScanLocationOverrideDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

interface ScanLocationDao {
    /** `null` quando a leitura falhou (não confundir com "nenhuma regra"). */
    suspend fun getOverrides(qrCodeId: String): List<ScanLocationOverrideDto>?

    /** Grava a regra no documento cujo id é a chave ([ScanLocationOverrideDto.id]). */
    suspend fun saveOverride(qrCodeId: String, override: ScanLocationOverrideDto): Boolean

    suspend fun deleteOverride(qrCodeId: String, key: String): Boolean
}

class ScanLocationDaoImpl(
    private val db: FirebaseFirestore
) : ScanLocationDao {

    private fun overrides(qrCodeId: String) =
        db.collection("qrcodes").document(qrCodeId).collection(COLLECTION)

    override suspend fun getOverrides(qrCodeId: String): List<ScanLocationOverrideDto>? = attempt("getOverrides") {
        overrides(qrCodeId).get().await().documents.mapNotNull { it.toObject(ScanLocationOverrideDto::class.java) }
    }

    override suspend fun saveOverride(qrCodeId: String, override: ScanLocationOverrideDto): Boolean = attempt("saveOverride") {
        overrides(qrCodeId).document(override.id).set(override).await()
        true
    } ?: false

    override suspend fun deleteOverride(qrCodeId: String, key: String): Boolean = attempt("deleteOverride") {
        overrides(qrCodeId).document(key).delete().await()
        true
    } ?: false

    private suspend fun <T> attempt(name: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "$name failed: ${e.javaClass.simpleName}")
        null
    }

    companion object {
        const val COLLECTION = "location_overrides"
        private const val TAG = "ScanLocationDao"
    }
}
