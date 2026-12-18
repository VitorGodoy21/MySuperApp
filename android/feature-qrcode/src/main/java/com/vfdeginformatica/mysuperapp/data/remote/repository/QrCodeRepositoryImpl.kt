package com.vfdeginformatica.mysuperapp.data.remote.repository

import com.vfdeginformatica.mysuperapp.data.mapper.toModel
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrCodeDao
import com.vfdeginformatica.mysuperapp.data.remote.dto.QrCodeDto
import com.vfdeginformatica.mysuperapp.domain.model.MuralComment
import com.vfdeginformatica.mysuperapp.domain.model.QrCode
import com.vfdeginformatica.mysuperapp.domain.model.toDto
import com.vfdeginformatica.mysuperapp.domain.repository.QrCodeRepository
import com.vfdeginformatica.mysuperapp.domain.repository.QrCodeDeletionRepository

class QrCodeRepositoryImpl(
    private val qrCodeDao: QrCodeDao
) : QrCodeRepository, QrCodeDeletionRepository {
    override suspend fun getQrCodes(): List<QrCodeDto>? {
        return qrCodeDao.getQrCodes()
    }

    override suspend fun getQrCode(id: String): QrCodeDto? {
        return qrCodeDao.getQrCode(id)
    }

    override suspend fun getQrCodeForDeletion(id: String): QrCodeDto? =
        qrCodeDao.getQrCodeForDeletion(id)

    override suspend fun createQrCode(qrCode: QrCode): QrCodeDto? {
        return qrCodeDao.createQrCode(qrCode.toDto())
    }

    override suspend fun updateQrCode(id: String, qrCode: QrCode): Boolean {
        val qrCodeDto = qrCode.toDto()
        return qrCodeDao.updateQrCode(id, qrCodeDto)
    }

    override suspend fun deleteComments(qrCodeId: String): Boolean = qrCodeDao.deleteComments(qrCodeId)

    override suspend fun deleteAccessLogs(qrCodeId: String): Boolean = qrCodeDao.deleteAccessLogs(qrCodeId)

    override suspend fun deleteQrCode(id: String): Boolean = qrCodeDao.deleteQrCode(id)

    override suspend fun getComments(qrCodeId: String): List<MuralComment>? {
        val dtos = qrCodeDao.getComments(qrCodeId) ?: return null
        return dtos.map { it.toModel() }
    }

    override suspend fun deleteComment(qrCodeId: String, commentId: String): Boolean {
        return qrCodeDao.deleteComment(qrCodeId, commentId)
    }

    override suspend fun addComment(qrCodeId: String, comment: MuralComment): Boolean {
        return qrCodeDao.addComment(qrCodeId, comment.toDto())
    }
}
