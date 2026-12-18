package com.vfdeginformatica.mysuperapp.domain.use_case.qrcode

import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.data.remote.dto.QrCodeDto
import com.vfdeginformatica.mysuperapp.testutil.FakeQrCodeRepository
import com.vfdeginformatica.mysuperapp.testutil.FakeQrImageRepository
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteQrCodeUseCaseTest {
    private val qr = FakeQrCodeRepository()
    private val images = FakeQrImageRepository()
    private val useCase = DeleteQrCodeUseCase(qr, DeleteQrImageUseCase(images))

    @Test
    fun `deletes children then parent and linked image`() = runTest {
        qr.fetchedQrCode = QrCodeDto(id = "qr", imagePath = "image")
        val result = useCase("qr").toList().last()

        assertTrue(result is Resource.Success)
        assertFalse(result.data!!.imageCleanupFailed)
        assertEquals(listOf("comments", "access_logs", "parent"), qr.deletionSteps)
        assertEquals(listOf("image"), images.deleted)
    }

    @Test
    fun `missing image path skips storage`() = runTest {
        qr.fetchedQrCode = QrCodeDto(id = "qr")
        val result = useCase("qr").toList().last()

        assertTrue(result is Resource.Success)
        assertFalse(result.data!!.imageCleanupFailed)
        assertTrue(images.deleted.isEmpty())
    }

    @Test
    fun `failed child or parent deletion stops and retains image`() = runTest {
        for ((failure, expected) in listOf(
            "comments" to listOf("comments"),
            "access_logs" to listOf("comments", "access_logs"),
            "parent" to listOf("comments", "access_logs", "parent")
        )) {
            qr.fetchedQrCode = QrCodeDto(id = "qr", imagePath = "image")
            qr.failedDeletionStep = failure
            qr.deletionSteps.clear()
            val result = useCase("qr").toList().last()
            assertTrue(result is Resource.Error)
            assertEquals(expected, qr.deletionSteps)
            assertTrue(images.deleted.isEmpty())
        }
    }

    @Test
    fun `failed image cleanup reports warning after successful document deletion`() = runTest {
        qr.fetchedQrCode = QrCodeDto(id = "qr", imagePath = "image")
        images.deleteSucceeds = false
        val result = useCase("qr").toList().last()

        assertTrue(result is Resource.Success)
        assertTrue(result.data!!.imageCleanupFailed)
        assertEquals(listOf("comments", "access_logs", "parent"), qr.deletionSteps)
    }
}
