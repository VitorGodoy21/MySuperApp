package com.vfdeginformatica.mysuperapp.domain.repository

import com.vfdeginformatica.mysuperapp.data.remote.dto.QrCodeDto

interface QrCodeDeletionRepository {
    suspend fun getQrCodeForDeletion(id: String): QrCodeDto?
    suspend fun deleteComments(qrCodeId: String): Boolean
    suspend fun deleteAccessLogs(qrCodeId: String): Boolean
    suspend fun deleteQrCode(id: String): Boolean
}
