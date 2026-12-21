package com.vfdeginformatica.mysuperapp.data.remote.repository

import com.vfdeginformatica.mysuperapp.data.remote.datasource.ScanLocationDao
import com.vfdeginformatica.mysuperapp.data.remote.dto.toDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.toModel
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationOverride
import com.vfdeginformatica.mysuperapp.domain.repository.ScanLocationRepository

class ScanLocationRepositoryImpl(
    private val dao: ScanLocationDao
) : ScanLocationRepository {
    override suspend fun getOverrides(qrCodeId: String): List<ScanLocationOverride>? =
        dao.getOverrides(qrCodeId)?.map { it.toModel() }

    override suspend fun saveOverride(qrCodeId: String, override: ScanLocationOverride): Boolean =
        dao.saveOverride(qrCodeId, override.toDto())

    override suspend fun deleteOverride(qrCodeId: String, key: String): Boolean =
        dao.deleteOverride(qrCodeId, key)
}
