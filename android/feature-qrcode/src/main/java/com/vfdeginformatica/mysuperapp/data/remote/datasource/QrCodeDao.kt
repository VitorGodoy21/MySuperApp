package com.vfdeginformatica.mysuperapp.data.remote.datasource

import com.vfdeginformatica.mysuperapp.data.remote.dto.MuralCommentDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.QrCodeDto

interface QrCodeDao {
    suspend fun getQrCodes(): List<QrCodeDto>?

    suspend fun getQrCode(id: String): QrCodeDto?

    suspend fun getQrCodeForDeletion(id: String): QrCodeDto?

    suspend fun createQrCode(qrCodeDto: QrCodeDto): QrCodeDto?

    suspend fun updateQrCode(id: String, qrCodeDto: QrCodeDto): Boolean

    suspend fun deleteComments(qrCodeId: String): Boolean

    suspend fun deleteAccessLogs(qrCodeId: String): Boolean

    suspend fun deleteQrCode(id: String): Boolean

    suspend fun getComments(qrCodeId: String): List<MuralCommentDto>?

    suspend fun deleteComment(qrCodeId: String, commentId: String): Boolean

    suspend fun addComment(qrCodeId: String, comment: MuralCommentDto): Boolean
}
