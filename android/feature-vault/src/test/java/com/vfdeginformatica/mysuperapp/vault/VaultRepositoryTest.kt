package com.vfdeginformatica.mysuperapp.vault

import com.vfdeginformatica.mysuperapp.data.local.vault.VaultIndex
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultIndexCodec
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultStoredEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultDocumentInfo
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntry
import com.vfdeginformatica.mysuperapp.domain.model.VaultEntryType
import com.vfdeginformatica.mysuperapp.domain.model.VaultStatus
import com.vfdeginformatica.mysuperapp.domain.repository.VaultAuthRequiredException
import com.vfdeginformatica.mysuperapp.domain.repository.VaultKeyInvalidatedException
import com.vfdeginformatica.mysuperapp.domain.repository.VaultLockedException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

@OptIn(ExperimentalCoroutinesApi::class)
class VaultRepositoryTest {
    private val scope = TestScope()
    private val vault = VaultFixture(UnconfinedTestDispatcher(scope.testScheduler))
    private val repository = vault.repository

    @After fun cleanup() = vault.close()

    private fun info(name: String, size: Long? = null) = VaultDocumentInfo(name, "text/plain", size)

    private suspend fun import(name: String, content: String) =
        repository.importFile("alice", info(name), content.byteInputStream())

    private suspend inline fun <reified T : Throwable> failsWith(block: () -> Unit): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw e
        }
        fail("Esperava ${T::class.simpleName}")
        error("unreachable")
    }

    @Test
    fun `content survives lock and unlock and is only readable while unlocked`() = scope.runTest {
        assertEquals(VaultStatus.NotCreated, repository.status("alice"))
        vault.createUnlocked()
        assertEquals(VaultStatus.Unlocked, repository.status("alice"))
        val file = import("segredo.txt", "conteúdo muito secreto")
        val note = repository.saveNote("alice", null, "  Minha nota  ", "texto da nota")
        assertEquals("Minha nota", note.name)

        repository.lock()
        assertEquals(VaultStatus.Locked, repository.status("alice"))
        failsWith<VaultLockedException> { repository.list("alice") }
        failsWith<VaultLockedException> { repository.readBytes("alice", file.id, 1024) }

        vault.keys.authenticated = false
        failsWith<VaultAuthRequiredException> { repository.unlock("alice") }
        assertEquals(VaultStatus.Locked, repository.status("alice"))

        vault.keys.authenticated = true
        repository.unlock("alice")
        assertEquals(setOf("segredo.txt", "Minha nota"), repository.list("alice").map { it.name }.toSet())
        assertEquals("conteúdo muito secreto", String(repository.readBytes("alice", file.id, 1024)))
        assertEquals("texto da nota", String(repository.readBytes("alice", note.id, 1024)))
        assertEquals(VaultEntryType.NOTE, repository.get("alice", note.id).type)
    }

    @Test
    fun `nothing readable is written to disk`() = scope.runTest {
        vault.createUnlocked()
        import("relatorio-confidencial.txt", "conteúdo muito secreto ".repeat(50))
        repository.saveNote("alice", null, "Senha do banco", "1234-5678")
        val needles = listOf("relatorio-confidencial", "muito secreto", "Senha do banco", "1234-5678")
        val files = vault.storeRoot.walkTopDown().filter { it.isFile }.toList()
        assertTrue(files.size >= 4)
        files.forEach { file ->
            val bytes = file.readBytes()
            needles.forEach { assertFalse("${file.name} expõe '$it'", bytes.containsSequence(it.toByteArray())) }
        }
    }

    @Test
    fun `tampered or swapped content is rejected`() = scope.runTest {
        vault.createUnlocked()
        val first = import("a.txt", "primeiro")
        val second = import("b.txt", "segundo")
        val firstBlob = File(vault.storeRoot, "alice/blobs/${first.id}.bin")
        val secondBlob = File(vault.storeRoot, "alice/blobs/${second.id}.bin")
        val original = firstBlob.readBytes()

        firstBlob.writeBytes(original.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        failsWith<IllegalStateException> { repository.readBytes("alice", first.id, 1024) }

        // Um blob válido de outro item não passa: o conteúdo é amarrado ao item pelos dados associados.
        firstBlob.writeBytes(secondBlob.readBytes())
        failsWith<IllegalStateException> { repository.export("alice", first.id, ByteArrayOutputStream()) }

        firstBlob.writeBytes(original.copyOf(original.size - 4))
        failsWith<IllegalStateException> { repository.readBytes("alice", first.id, 1024) }

        firstBlob.writeBytes(original)
        assertEquals("primeiro", String(repository.readBytes("alice", first.id, 1024)))
    }

    @Test
    fun `tampered index is reported and never wipes content`() = scope.runTest {
        vault.createUnlocked()
        import("a.txt", "primeiro")
        val index = File(vault.storeRoot, "alice/index.enc")
        val original = index.readBytes()
        index.writeBytes(original.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })

        failsWith<IllegalStateException> { repository.list("alice") }
        repository.lock()
        repository.unlock("alice")
        assertEquals(1, vault.blobFiles().size)

        index.writeBytes(original)
        assertEquals(listOf("a.txt"), repository.list("alice").map { it.name })
    }

    @Test
    fun `vaults are separated per account`() = scope.runTest {
        vault.createUnlocked()
        val file = import("a.txt", "da alice")
        failsWith<IllegalStateException> { repository.list("bob") }

        vault.account.user.value = "bob"
        assertEquals(VaultStatus.NoAccount, repository.status("alice"))
        failsWith<IllegalStateException> { repository.readBytes("alice", file.id, 1024) }
        assertEquals(VaultStatus.NotCreated, repository.status("bob"))
        vault.createUnlocked("bob")
        assertTrue(repository.list("bob").isEmpty())

        // Mesmo copiando o blob da alice para o cofre do bob, a chave e os dados associados não batem.
        val stolen = File(vault.storeRoot, "bob/blobs/${file.id}.bin")
        File(vault.storeRoot, "alice/blobs/${file.id}.bin").copyTo(stolen)
        repository.lock()
        repository.unlock("bob")
        assertFalse("blob sem registro é removido", stolen.exists())
    }

    @Test
    fun `failed import leaves no trace`() = scope.runTest {
        vault.createUnlocked()
        val broken = object : InputStream() {
            private var served = 0
            override fun read(): Int = if (served++ < 10) 'x'.code else throw IOException("leitura interrompida")
        }
        failsWith<IOException> { repository.importFile("alice", info("quebrado.bin"), broken) }
        assertTrue(repository.list("alice").isEmpty())
        assertTrue(vault.blobFiles().isEmpty())

        failsWith<IllegalStateException> {
            repository.importFile("alice", info("gigante.bin", Long.MAX_VALUE), "x".byteInputStream())
        }
        assertTrue(vault.blobFiles().isEmpty())
    }

    @Test
    fun `note update replaces content and rename and delete keep the index consistent`() = scope.runTest {
        vault.createUnlocked()
        val note = repository.saveNote("alice", null, "Nota", "versão 1")
        val updated = repository.saveNote("alice", note.id, "Nota editada", "versão 2")
        assertEquals(note.id, updated.id)
        assertEquals(note.createdAt, updated.createdAt)
        assertTrue(updated.updatedAt > note.updatedAt)
        assertEquals("versão 2", String(repository.readBytes("alice", note.id, 1024)))
        assertEquals(1, vault.blobFiles().size)

        failsWith<IllegalStateException> { repository.saveNote("alice", "inexistente", "x", "y") }
        failsWith<IllegalStateException> { repository.saveNote("alice", null, "   ", "y") }
        assertEquals(1, vault.blobFiles().size)

        val file = import("a/b\\c.txt", "arquivo")
        assertEquals("a b c.txt", file.name)
        assertEquals("novo.txt", repository.rename("alice", file.id, " novo.txt ").name)
        failsWith<IllegalStateException> { repository.rename("alice", file.id, "  ") }
        failsWith<IllegalStateException> { repository.readBytes("alice", file.id, 3) }

        repository.delete("alice", file.id)
        assertEquals(listOf("Nota editada"), repository.list("alice").map { it.name })
        assertEquals(1, vault.blobFiles().size)
    }

    @Test
    fun `export and temporary copy return the original bytes`() = scope.runTest {
        vault.createUnlocked()
        val content = ByteArray(3 * 1024 * 1024 + 17) { (it * 31).toByte() }
        val file = repository.importFile("alice", VaultDocumentInfo("grande.pdf", "application/pdf", content.size.toLong()), content.inputStream())
        assertEquals(content.size.toLong(), file.size)

        val exported = ByteArrayOutputStream()
        repository.export("alice", file.id, exported)
        assertArrayEquals(content, exported.toByteArray())

        val temp = repository.decryptToTemp("alice", file.id)
        assertArrayEquals(content, temp.readBytes())
        repository.clearTemp()
        assertFalse(temp.exists())
    }

    @Test
    fun `invalidated key makes the vault unrecoverable until it is wiped`() = scope.runTest {
        vault.createUnlocked()
        import("a.txt", "primeiro")
        repository.lock()
        vault.keys.invalidated += "alice"

        failsWith<VaultKeyInvalidatedException> { repository.unlock("alice") }
        assertEquals(VaultStatus.Invalidated, repository.status("alice"))

        repository.wipe("alice")
        assertEquals(VaultStatus.NotCreated, repository.status("alice"))
        assertFalse(File(vault.storeRoot, "alice").exists())
        vault.createUnlocked()
        assertTrue(repository.list("alice").isEmpty())
    }

    @Test
    fun `vault cannot be created without a secure lock screen or twice`() = scope.runTest {
        vault.keys.deviceSecure = false
        assertEquals(VaultStatus.DeviceNotSecure, repository.status("alice"))
        vault.keys.authenticated = true
        failsWith<IllegalStateException> { repository.create("alice") }
        assertFalse(File(vault.storeRoot, "alice").exists())

        vault.keys.deviceSecure = true
        vault.keys.authenticated = false
        failsWith<VaultAuthRequiredException> { repository.create("alice") }
        assertEquals(VaultStatus.NotCreated, repository.status("alice"))
        assertFalse(vault.keys.hasKey("alice"))

        vault.createUnlocked()
        failsWith<IllegalStateException> { repository.create("alice") }
        vault.keys.deviceSecure = false
        repository.lock()
        assertEquals(VaultStatus.Invalidated, repository.status("alice"))
    }

    @Test
    fun `lock and unlock during an import never drops the content being written`() = scope.runTest {
        vault.createUnlocked()
        val content = ByteArray(200_000) { (it * 7).toByte() }
        val source = object : InputStream() {
            private val data = content.inputStream()
            private var interrupted = false
            override fun read(): Int = data.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (!interrupted && data.available() < content.size) {
                    interrupted = true
                    repository.lock()
                    kotlinx.coroutines.runBlocking { repository.unlock("alice") }
                }
                return data.read(b, off, len)
            }
        }
        val entry = repository.importFile("alice", info("grande.bin"), source)
        assertArrayEquals(content, repository.readBytes("alice", entry.id, Long.MAX_VALUE))
    }

    @Test
    fun `missing index is an error and never treated as an empty vault`() = scope.runTest {
        vault.createUnlocked()
        import("a.txt", "primeiro")
        val index = File(vault.storeRoot, "alice/index.enc")
        val saved = index.readBytes()
        assertTrue(index.delete())

        repository.lock()
        repository.unlock("alice")
        assertEquals(1, vault.blobFiles().size)
        failsWith<IllegalStateException> { repository.list("alice") }
        failsWith<IllegalStateException> { import("b.txt", "segundo") }
        assertEquals(1, vault.blobFiles().size)

        index.writeBytes(saved)
        assertEquals(listOf("a.txt"), repository.list("alice").map { it.name })
    }

    @Test
    fun `video content is decrypted on demand at any position without a plaintext copy`() = scope.runTest {
        vault.createUnlocked()
        val content = ByteArray(3 * 1024 * 1024 + 4321) { (it * 13 + it / 7).toByte() }
        val video = repository.importFile(
            "alice", VaultDocumentInfo("Viagem.MP4", "", content.size.toLong()), content.inputStream(),
        )
        assertEquals(com.vfdeginformatica.mysuperapp.domain.model.VaultPreviewKind.VIDEO, video.previewKind)
        assertEquals(
            com.vfdeginformatica.mysuperapp.domain.model.VaultPreviewKind.VIDEO,
            VaultEntry("x", VaultEntryType.FILE, "sem-extensao", "video/webm").previewKind,
        )

        val opened = repository.openContent("alice", video.id)
        assertEquals(content.size.toLong(), opened.size)
        // Saltos para frente e para trás, cruzando os segmentos cifrados de 1 MiB.
        listOf(0, 1_048_570, 3_000_000, 5, content.size - 10, 2_097_152).forEach { start ->
            val buffer = ByteArray(8192)
            var filled = 0
            while (filled < buffer.size) {
                val read = opened.read(start + filled.toLong(), buffer, filled, buffer.size - filled)
                if (read < 0) break
                filled += read
            }
            val expected = content.copyOfRange(start, minOf(content.size, start + buffer.size))
            assertEquals(expected.size, filled)
            assertArrayEquals(expected, buffer.copyOf(filled))
        }
        assertEquals(-1, opened.read(content.size.toLong(), ByteArray(4), 0, 4))
        assertTrue("nenhuma cópia em claro é criada", vault.tempRoot.listFiles().orEmpty().isEmpty())

        // Uma leitura aberta termina com o que já tinha; novas aberturas exigem o cofre desbloqueado.
        repository.lock()
        failsWith<VaultLockedException> { repository.openContent("alice", video.id) }
        opened.close()
        try {
            opened.read(0, ByteArray(4), 0, 4)
            fail("Leitura depois de fechar deveria falhar")
        } catch (_: IOException) {
        }

        repository.unlock("alice")
        val blob = vault.blobFiles().single()
        val original = blob.readBytes()
        blob.writeBytes(original.copyOf().also { it[2_000_000] = (it[2_000_000] + 1).toByte() })
        val tampered = repository.openContent("alice", video.id)
        assertEquals(content[10], ByteArray(1).also { tampered.read(10, it, 0, 1) }[0])
        try {
            tampered.read(1_999_000, ByteArray(4096), 0, 4096)
            fail("Trecho alterado deveria ser rejeitado")
        } catch (_: IOException) {
        }
        tampered.close()
    }

    @Test
    fun `index codec round trips and rejects damaged data`() {
        val entries = listOf(
            VaultStoredEntry(VaultEntry("1", VaultEntryType.FILE, "Ação.pdf", "application/pdf", 10, 1, 2), "b1"),
            VaultStoredEntry(VaultEntry("2", VaultEntryType.NOTE, "Nota", "text/plain", 0, 3, 4), "b2"),
        )
        val encoded = VaultIndexCodec.encode(VaultIndex(entries))
        assertEquals(VaultIndex(entries), VaultIndexCodec.decode(encoded))
        assertTrue(VaultIndexCodec.decode(VaultIndexCodec.encode(VaultIndex())).entries.isEmpty())
        try {
            VaultIndexCodec.decode(encoded.copyOf(encoded.size - 3))
            fail("Índice truncado deveria falhar")
        } catch (_: IOException) {
        }
    }
}
