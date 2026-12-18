package com.vfdeginformatica.mysuperapp.vault

import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordCodec
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordGenerator
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordOptions
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordSet
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordTombstone
import com.vfdeginformatica.mysuperapp.domain.model.VaultRecoveryKey
import com.vfdeginformatica.mysuperapp.domain.model.toVaultSections
import com.vfdeginformatica.mysuperapp.domain.repository.VaultLockedException
import com.vfdeginformatica.mysuperapp.domain.repository.VaultWrongRecoveryKeyException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.SecureRandom

@OptIn(ExperimentalCoroutinesApi::class)
class VaultPasswordTest {
    private val scope = TestScope()
    private val io = UnconfinedTestDispatcher(scope.testScheduler)
    private val deviceA = VaultFixture(io)
    private val deviceB = VaultFixture(io, deviceA.remote, device = "b", storage = deviceA.storage).also { it.clock = 500_000L }
    private val passwords = deviceA.passwords
    private val key = ByteArray(32) { (it + 1).toByte() }

    @After
    fun cleanup() {
        deviceA.close()
        deviceB.close()
    }

    private fun entry(title: String, password: String = "s3nh4", username: String = "", url: String = "", favorite: Boolean = false) =
        VaultPassword(title = title, password = password, username = username, url = url, isFavorite = favorite)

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

    // ---- lógica pura

    @Test
    fun `sections put favorites first and group by letter ignoring accents`() {
        val items = listOf(
            entry("netflix").copy(id = "1"),
            entry("Água e luz", favorite = true).copy(id = "2"),
            entry("Amazon").copy(id = "3"),
            entry("99 Táxi").copy(id = "4"),
            entry("Banco", username = "conta 123", url = "banco.com.br").copy(id = "5"),
        )
        val sections = items.toVaultSections("")
        assertEquals(listOf("Favoritas", "A", "B", "N", "#"), sections.map { it.label })
        assertTrue(sections.first().isFavorites)
        assertEquals(listOf("Água e luz", "Amazon"), sections[1].items.map { it.title })
        assertEquals(listOf("99 Táxi"), sections.last().items.map { it.title })

        assertEquals(listOf("B"), items.toVaultSections("CONTA").map { it.label })
        assertEquals(listOf("B"), items.toVaultSections("banco.com").map { it.label })
        assertEquals(listOf("Favoritas", "A"), items.toVaultSections("agua").map { it.label })
        assertTrue(items.toVaultSections("inexistente").isEmpty())
    }

    @Test
    fun `generator honours length and the chosen character sets`() {
        val random = SecureRandom()
        repeat(50) {
            val all = VaultPasswordGenerator.generate(VaultPasswordOptions(length = 12), random)
            assertEquals(12, all.length)
            assertTrue(all.any { it.isLowerCase() } && all.any { it.isUpperCase() } && all.any { it.isDigit() })
            assertTrue(all.any { !it.isLetterOrDigit() })
            assertFalse(all.any { it in "lIO01" })
        }
        val digits = VaultPasswordGenerator.generate(
            VaultPasswordOptions(length = 200, lowercase = false, uppercase = false, symbols = false), random,
        )
        assertEquals(VaultPasswordGenerator.MAX_LENGTH, digits.length)
        assertTrue(digits.all { it.isDigit() })
        assertEquals(VaultPasswordGenerator.MIN_LENGTH, VaultPasswordGenerator.generate(VaultPasswordOptions(length = 1)).length)
        assertNotEquals(
            VaultPasswordGenerator.generate(VaultPasswordOptions(), random),
            VaultPasswordGenerator.generate(VaultPasswordOptions(), random),
        )
        try {
            VaultPasswordGenerator.generate(VaultPasswordOptions(lowercase = false, uppercase = false, digits = false, symbols = false))
            fail("Sem conjuntos deveria falhar")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun `recovery key round trips, tolerates formatting and detects typos`() {
        repeat(20) {
            val random = VaultRecoveryKey.generate()
            assertArrayEquals(random, VaultRecoveryKey.decode(VaultRecoveryKey.encode(random)))
        }
        val encoded = VaultRecoveryKey.encode(key)
        assertEquals(11, encoded.split("-").size)
        assertTrue(encoded.split("-").all { it.length == 5 })
        assertEquals(encoded.takeLast(5), VaultRecoveryKey.lastGroup(encoded))
        assertArrayEquals(key, VaultRecoveryKey.decode(encoded.lowercase().replace("-", "  ")))
        assertArrayEquals(key, VaultRecoveryKey.decode(encoded.replace('0', 'O').replace('1', 'l')))

        val wrong = encoded.replaceRange(3, 4, if (encoded[3] == 'A') "B" else "A")
        listOf(wrong, encoded.dropLast(1), encoded + "A", encoded.replaceRange(0, 1, "U"), "").forEach { text ->
            try {
                VaultRecoveryKey.decode(text)
                fail("Deveria rejeitar '$text'")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun `merge keeps the latest edit and the latest deletion regardless of side`() {
        val old = VaultPassword(id = "1", title = "Banco", password = "antiga", updatedAt = 10)
        val new = old.copy(password = "nova", updatedAt = 20)
        val other = VaultPassword(id = "2", title = "Email", password = "x", updatedAt = 5)
        val left = VaultPasswordSet(listOf(old, other))
        val right = VaultPasswordSet(listOf(new), listOf(VaultPasswordTombstone("2", 6)))

        val merged = left.mergeWith(right, now = 100)
        assertEquals(merged, right.mergeWith(left, now = 100))
        assertEquals(listOf(new), merged.passwords)
        assertEquals(listOf(VaultPasswordTombstone("2", 6)), merged.tombstones)

        // Uma edição posterior à exclusão traz o item de volta; a exclusão posterior remove.
        val revived = other.copy(password = "y", updatedAt = 7)
        assertEquals(listOf("1", "2"), merged.mergeWith(VaultPasswordSet(listOf(revived)), 100).passwords.map { it.id })
        assertTrue(merged.mergeWith(VaultPasswordSet(listOf(revived)), 100).tombstones.isEmpty())
        assertTrue(VaultPasswordSet(listOf(new)).mergeWith(VaultPasswordSet(tombstones = listOf(VaultPasswordTombstone("1", 20))), 100).passwords.isEmpty())

        val expired = VaultPasswordSet(tombstones = listOf(VaultPasswordTombstone("9", 0)))
        assertTrue(expired.mergeWith(VaultPasswordSet(), VaultPasswordSet.TOMBSTONE_TTL_MILLIS + 1).tombstones.isEmpty())
        assertEquals(merged, VaultPasswordCodec.decode(VaultPasswordCodec.encode(merged)))
    }

    // ---- armazenamento local

    @Test
    fun `passwords are stored encrypted, survive a lock and need the vault unlocked`() = scope.runTest {
        deviceA.createUnlocked()
        assertTrue(passwords.list("alice").isEmpty())
        val saved = passwords.save("alice", entry("  Banco do Vitor ", "segredo-do-banco", " vitor@example.com ", " banco.example "))
        assertEquals("Banco do Vitor", saved.title)
        assertEquals("vitor@example.com", saved.username)
        assertEquals("segredo-do-banco", saved.password)
        val edited = passwords.save("alice", saved.copy(password = "outra senha ", isFavorite = true))
        assertEquals(saved.createdAt, edited.createdAt)
        assertTrue(edited.updatedAt > saved.updatedAt)
        assertEquals("outra senha ", passwords.get("alice", saved.id).password)

        failsWith<IllegalStateException> { passwords.save("alice", entry("", "x")) }
        failsWith<IllegalStateException> { passwords.save("alice", entry("Sem senha", "")) }
        failsWith<IllegalStateException> { passwords.save("alice", entry("Fantasma").copy(id = "nao-existe")) }
        failsWith<IllegalStateException> { passwords.list("bob") }

        val disk = deviceA.storeRoot.walkTopDown().filter { it.isFile }.toList()
        assertTrue(disk.any { it.name == "passwords.enc" })
        listOf("Banco do Vitor", "outra senha", "vitor@example", "banco.example").forEach { needle ->
            disk.forEach { assertFalse("${it.name} expõe '$needle'", it.readBytes().containsSequence(needle.toByteArray())) }
        }

        deviceA.repository.lock()
        failsWith<VaultLockedException> { passwords.list("alice") }
        failsWith<VaultLockedException> { passwords.save("alice", entry("Bloqueado")) }
        deviceA.repository.unlock("alice")
        assertEquals(listOf("Banco do Vitor"), passwords.list("alice").map { it.title })

        passwords.delete("alice", saved.id)
        passwords.delete("alice", saved.id)
        assertTrue(passwords.list("alice").isEmpty())
        failsWith<IllegalStateException> { passwords.get("alice", saved.id) }
    }

    // ---- backup na nuvem

    @Test
    fun `backup uploads only ciphertext and a second device restores with the recovery key`() = scope.runTest {
        deviceA.createUnlocked()
        deviceB.createUnlocked()
        passwords.save("alice", entry("Banco", "segredo-do-banco", "vitor@example.com"))
        assertFalse(passwords.syncInfo("alice").isEnabled)
        passwords.sync("alice")
        assertEquals(0, deviceA.remote.writes)

        assertFalse(passwords.hasRemoteBackup("alice"))
        passwords.enableSync("alice", key)
        val uploaded = checkNotNull(deviceA.remote.snapshot)
        assertEquals(1L, uploaded.revision)
        listOf("Banco", "segredo-do-banco", "vitor@example").forEach {
            assertFalse(uploaded.ciphertext.containsSequence(it.toByteArray()))
        }
        assertEquals(false, passwords.syncInfo("alice").hasPendingChanges)
        assertArrayEquals(key, passwords.recoveryKey("alice"))
        passwords.sync("alice")
        assertEquals("sem alterações não há novo envio", 1, deviceA.remote.writes)

        failsWith<IllegalStateException> { deviceB.passwords.enableSync("alice", ByteArray(32) { 9 }) }
        failsWith<VaultWrongRecoveryKeyException> { deviceB.passwords.connectSync("alice", ByteArray(32) { 9 }) }
        assertFalse(deviceB.passwords.syncInfo("alice").isEnabled)
        assertTrue(deviceB.passwords.list("alice").isEmpty())

        deviceB.passwords.save("alice", entry("Email", "so-no-b"))
        deviceB.passwords.connectSync("alice", key)
        assertEquals(setOf("Banco", "Email"), deviceB.passwords.list("alice").map { it.title }.toSet())
        assertEquals("segredo-do-banco", deviceB.passwords.list("alice").first { it.title == "Banco" }.password)

        passwords.sync("alice")
        assertEquals(setOf("Banco", "Email"), passwords.list("alice").map { it.title }.toSet())
    }

    @Test
    fun `edits and deletions propagate between devices and the latest edit wins`() = scope.runTest {
        deviceA.createUnlocked()
        deviceB.createUnlocked()
        val bank = passwords.save("alice", entry("Banco", "v1"))
        val mail = passwords.save("alice", entry("Email", "m1"))
        passwords.enableSync("alice", key)
        deviceB.passwords.connectSync("alice", key)

        passwords.save("alice", bank.copy(password = "v2-do-a"))
        deviceB.passwords.save("alice", deviceB.passwords.get("alice", bank.id).copy(password = "v3-do-b"))
        deviceB.passwords.delete("alice", mail.id)
        assertTrue(deviceB.passwords.syncInfo("alice").hasPendingChanges)

        passwords.sync("alice")
        deviceB.passwords.sync("alice")
        passwords.sync("alice")
        assertFalse(passwords.syncInfo("alice").hasPendingChanges)
        listOf(passwords, deviceB.passwords).forEach { device ->
            assertEquals(listOf("Banco"), device.list("alice").map { it.title })
            assertEquals("v3-do-b", device.get("alice", bank.id).password)
        }
    }

    @Test
    fun `concurrent upload from another device is merged instead of overwritten`() = scope.runTest {
        deviceA.createUnlocked()
        deviceB.createUnlocked()
        passwords.save("alice", entry("Banco"))
        passwords.enableSync("alice", key)
        deviceB.passwords.connectSync("alice", key)

        passwords.save("alice", entry("Do A"))
        deviceB.passwords.save("alice", entry("Do B"))
        // O aparelho B envia entre a leitura e a gravação do A.
        deviceA.remote.beforeNextWrite = { kotlinx.coroutines.runBlocking { deviceB.passwords.sync("alice") } }
        passwords.sync("alice")

        assertEquals(setOf("Banco", "Do A", "Do B"), passwords.list("alice").map { it.title }.toSet())
        deviceB.passwords.sync("alice")
        assertEquals(setOf("Banco", "Do A", "Do B"), deviceB.passwords.list("alice").map { it.title }.toSet())
    }

    @Test
    fun `offline changes stay local and pending, and a deleted backup disables sync`() = scope.runTest {
        deviceA.createUnlocked()
        deviceB.createUnlocked()
        deviceA.remote.offline = true
        failsWith<IllegalStateException> { passwords.enableSync("alice", key) }
        assertFalse(passwords.syncInfo("alice").isEnabled)

        deviceA.remote.offline = false
        passwords.enableSync("alice", key)
        deviceB.passwords.connectSync("alice", key)
        deviceA.remote.offline = true
        passwords.save("alice", entry("Offline"))
        failsWith<IllegalStateException> { passwords.sync("alice") }
        assertTrue(passwords.syncInfo("alice").hasPendingChanges)
        assertEquals(listOf("Offline"), passwords.list("alice").map { it.title })

        deviceA.remote.offline = false
        passwords.sync("alice")
        assertFalse(passwords.syncInfo("alice").hasPendingChanges)

        deviceB.passwords.deleteRemoteBackup("alice")
        assertFalse(deviceB.passwords.syncInfo("alice").isEnabled)
        failsWith<IllegalStateException> { passwords.sync("alice") }
        assertFalse("o backup apagado não é recriado em silêncio", passwords.syncInfo("alice").isEnabled)
        assertEquals(null, deviceA.remote.snapshot)
        assertEquals(listOf("Offline"), passwords.list("alice").map { it.title })
        failsWith<IllegalStateException> { passwords.recoveryKey("alice") }
    }

    @Test
    fun `tampered backup never replaces local passwords`() = scope.runTest {
        deviceA.createUnlocked()
        passwords.save("alice", entry("Banco", "intacta"))
        passwords.enableSync("alice", key)
        val good = checkNotNull(deviceA.remote.snapshot)
        deviceA.remote.snapshot = com.vfdeginformatica.mysuperapp.domain.repository.VaultRemoteSnapshot(
            good.revision, good.ciphertext.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() },
        )
        passwords.save("alice", entry("Nova"))
        failsWith<IllegalStateException> { passwords.sync("alice") }
        assertEquals(setOf("Banco", "Nova"), passwords.list("alice").map { it.title }.toSet())
        assertFalse("um backup que não abre mais desliga a sincronização", passwords.syncInfo("alice").isEnabled)
    }

    @Test
    fun `backup recreated with another key disables sync on the other device and keeps its passwords`() = scope.runTest {
        deviceA.createUnlocked()
        deviceB.createUnlocked()
        passwords.save("alice", entry("Banco"))
        passwords.enableSync("alice", key)
        deviceB.passwords.connectSync("alice", key)

        deviceB.passwords.deleteRemoteBackup("alice")
        deviceB.passwords.enableSync("alice", ByteArray(32) { 42 })
        passwords.save("alice", entry("Só no A"))

        val error = failsWith<IllegalStateException> { passwords.sync("alice") }
        assertTrue(error.message.orEmpty().contains("substituído"))
        assertFalse(passwords.syncInfo("alice").isEnabled)
        assertEquals(setOf("Banco", "Só no A"), passwords.list("alice").map { it.title }.toSet())
        passwords.sync("alice")
        assertEquals(listOf("Banco"), deviceB.passwords.list("alice").map { it.title })
    }

    @Test
    fun `deletion still reaches a stale device after the tombstone expired`() = scope.runTest {
        deviceA.createUnlocked()
        deviceB.createUnlocked()
        val gone = passwords.save("alice", entry("Excluída"))
        passwords.save("alice", entry("Fica"))
        passwords.enableSync("alice", key)
        deviceB.passwords.connectSync("alice", key)

        passwords.delete("alice", gone.id)
        // O prazo da marca de exclusão passa (ou o relógio do A anda para frente) antes de o B sincronizar.
        deviceA.clock += VaultPasswordSet.TOMBSTONE_TTL_MILLIS + 10
        passwords.sync("alice")
        deviceB.passwords.save("alice", entry("Nova no B"))

        deviceB.passwords.sync("alice")
        assertEquals(setOf("Fica", "Nova no B"), deviceB.passwords.list("alice").map { it.title }.toSet())
        passwords.sync("alice")
        assertEquals(setOf("Fica", "Nova no B"), passwords.list("alice").map { it.title }.toSet())
    }

    @Test
    fun `saving a form opened before a newer version arrived is rejected`() = scope.runTest {
        deviceA.createUnlocked()
        val opened = passwords.save("alice", entry("Banco", "v1"))
        passwords.save("alice", opened.copy(password = "v2 vinda de outro aparelho"))

        failsWith<IllegalStateException> { passwords.save("alice", opened.copy(isFavorite = true)) }
        assertEquals("v2 vinda de outro aparelho", passwords.get("alice", opened.id).password)
        assertFalse(passwords.get("alice", opened.id).isFavorite)
    }
}
