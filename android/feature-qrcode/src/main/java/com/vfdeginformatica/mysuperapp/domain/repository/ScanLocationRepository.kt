package com.vfdeginformatica.mysuperapp.domain.repository

import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationOverride

/** Locais informados pelo dono para as leituras de um QR (`qrcodes/{id}/location_overrides`). */
interface ScanLocationRepository {
    /** `null` quando não foi possível ler. */
    suspend fun getOverrides(qrCodeId: String): List<ScanLocationOverride>?
    suspend fun saveOverride(qrCodeId: String, override: ScanLocationOverride): Boolean
    suspend fun deleteOverride(qrCodeId: String, key: String): Boolean
}
