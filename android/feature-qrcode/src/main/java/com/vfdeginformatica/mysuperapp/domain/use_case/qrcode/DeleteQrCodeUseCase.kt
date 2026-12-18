package com.vfdeginformatica.mysuperapp.domain.use_case.qrcode

import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.repository.QrCodeDeletionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

data class QrCodeDeletionResult(val imageCleanupFailed: Boolean)

class DeleteQrCodeUseCase @Inject constructor(
    private val repository: QrCodeDeletionRepository,
    private val deleteQrImage: DeleteQrImageUseCase
) {
    operator fun invoke(id: String): Flow<Resource<QrCodeDeletionResult>> = flow {
        emit(Resource.Loading())
        val result = try {
            val qrCode = repository.getQrCodeForDeletion(id)
            when {
                qrCode == null -> Resource.Error("Não foi possível carregar o QR Code. Tente novamente.")
                !repository.deleteComments(id) -> Resource.Error("Não foi possível excluir os comentários. O QR Code foi mantido.")
                !repository.deleteAccessLogs(id) -> Resource.Error("Não foi possível excluir os acessos. O QR Code foi mantido.")
                !repository.deleteQrCode(id) -> Resource.Error("Não foi possível excluir o QR Code. Tente novamente.")
                else -> {
                    val imageCleanupFailed = if (qrCode.imagePath.isBlank()) {
                        false
                    } else {
                        try {
                            !deleteQrImage(qrCode.imagePath)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            true
                        }
                    }
                    Resource.Success(QrCodeDeletionResult(imageCleanupFailed))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Resource.Error("Não foi possível excluir o QR Code. Tente novamente.")
        }
        emit(result)
    }
}
