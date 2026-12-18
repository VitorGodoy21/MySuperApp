package com.vfdeginformatica.mysuperapp.domain.model

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.SecureRandom

/** Senha guardada no cofre. O conjunto inteiro vive num único arquivo cifrado do aparelho. */
data class VaultPassword(
    val id: String = "",
    val title: String = "",
    val username: String = "",
    val password: String = "",
    val url: String = "",
    val notes: String = "",
    val isFavorite: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    /** Letra do grupo na lista: primeira letra do título sem acento, ou `#`. */
    val groupLabel: String
        get() = title.vaultSearchKey().firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' }?.toString() ?: "#"

    fun normalized(): VaultPassword = copy(
        title = VaultEntry.cleanName(title),
        username = username.trim().take(MAX_FIELD_LENGTH),
        password = password.take(MAX_FIELD_LENGTH),
        url = url.trim().take(MAX_FIELD_LENGTH),
        notes = notes.trim().take(MAX_NOTES_LENGTH),
    )

    fun validationError(): String? = when {
        title.isBlank() -> "Informe o título"
        password.isEmpty() -> "Informe a senha"
        else -> null
    }

    companion object {
        const val MAX_FIELD_LENGTH = 500
        const val MAX_NOTES_LENGTH = 4000
    }
}

/** Marca de exclusão: propaga a remoção para outros aparelhos na sincronização. */
data class VaultPasswordTombstone(val id: String, val deletedAt: Long)

/** Tudo o que é gravado no aparelho e enviado (cifrado) à nuvem. Mantido ordenado por id. */
data class VaultPasswordSet(
    val passwords: List<VaultPassword> = emptyList(),
    val tombstones: List<VaultPasswordTombstone> = emptyList(),
) {
    fun normalized(now: Long): VaultPasswordSet = VaultPasswordSet(
        passwords = passwords.sortedBy { it.id },
        tombstones = tombstones.filter { now - it.deletedAt < TOMBSTONE_TTL_MILLIS }.sortedBy { it.id },
    )

    /**
     * Mescla item a item: vence a versão alterada por último e uma exclusão posterior remove o item.
     * O resultado não depende de qual lado é `this` ou [other].
     */
    fun mergeWith(other: VaultPasswordSet, now: Long): VaultPasswordSet {
        val newest = (passwords + other.passwords).groupBy { it.id }.mapValues { (_, versions) ->
            versions.maxWith(compareBy<VaultPassword> { it.updatedAt }.thenBy { it.toString() })
        }
        val deleted = (tombstones + other.tombstones).groupBy { it.id }.mapValues { (_, marks) ->
            marks.maxOf { it.deletedAt }
        }
        val kept = newest.values.filter { password -> (deleted[password.id] ?: Long.MIN_VALUE) < password.updatedAt }
        val keptIds = kept.map { it.id }.toSet()
        return VaultPasswordSet(
            passwords = kept,
            tombstones = deleted.filterKeys { it !in keptIds }.map { VaultPasswordTombstone(it.key, it.value) },
        ).normalized(now)
    }

    companion object {
        const val TOMBSTONE_TTL_MILLIS = 90L * 24 * 60 * 60 * 1000
    }
}

data class VaultPasswordSection(val label: String, val isFavorites: Boolean, val items: List<VaultPassword>)

/** Favoritas no topo e, abaixo, todas as senhas agrupadas por letra em ordem alfabética. */
fun List<VaultPassword>.toVaultSections(query: String): List<VaultPasswordSection> {
    val key = query.trim().vaultSearchKey()
    val visible = filter { password ->
        key.isEmpty() || listOf(password.title, password.username, password.url).any { it.vaultSearchKey().contains(key) }
    }.sortedWith(compareBy<VaultPassword> { it.title.vaultSearchKey() }.thenBy { it.id })
    val letters = visible.groupBy { it.groupLabel }
        .toSortedMap(compareBy<String> { it == "#" }.thenBy { it })
        .map { (label, items) -> VaultPasswordSection(label, false, items) }
    val favorites = visible.filter { it.isFavorite }
    return if (favorites.isEmpty()) letters else listOf(VaultPasswordSection("Favoritas", true, favorites)) + letters
}

/** Formato binário fixo do conjunto de senhas (sempre cifrado antes de sair da memória). */
object VaultPasswordCodec {
    private const val VERSION = 1
    private const val MAX_ITEMS = 100_000

    fun encode(set: VaultPasswordSet): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(VERSION)
            out.writeInt(set.passwords.size)
            set.passwords.forEach {
                out.writeUTF(it.id)
                out.writeUTF(it.title)
                out.writeUTF(it.username)
                out.writeUTF(it.password)
                out.writeUTF(it.url)
                out.writeUTF(it.notes)
                out.writeBoolean(it.isFavorite)
                out.writeLong(it.createdAt)
                out.writeLong(it.updatedAt)
            }
            out.writeInt(set.tombstones.size)
            set.tombstones.forEach {
                out.writeUTF(it.id)
                out.writeLong(it.deletedAt)
            }
        }
        return bytes.toByteArray()
    }

    fun decode(bytes: ByteArray): VaultPasswordSet = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        check(input.readInt() == VERSION) { "Estas senhas foram gravadas por uma versão mais nova do app" }
        val passwordCount = input.readInt()
        check(passwordCount in 0..MAX_ITEMS) { "Arquivo de senhas inválido" }
        val passwords = List(passwordCount) {
            VaultPassword(
                id = input.readUTF(),
                title = input.readUTF(),
                username = input.readUTF(),
                password = input.readUTF(),
                url = input.readUTF(),
                notes = input.readUTF(),
                isFavorite = input.readBoolean(),
                createdAt = input.readLong(),
                updatedAt = input.readLong(),
            )
        }
        val tombstoneCount = input.readInt()
        check(tombstoneCount in 0..MAX_ITEMS) { "Arquivo de senhas inválido" }
        VaultPasswordSet(passwords, List(tombstoneCount) { VaultPasswordTombstone(input.readUTF(), input.readLong()) })
    }
}

data class VaultPasswordOptions(
    val length: Int = 20,
    val lowercase: Boolean = true,
    val uppercase: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
) {
    val isValid: Boolean get() = lowercase || uppercase || digits || symbols
}

object VaultPasswordGenerator {
    const val MIN_LENGTH = 8
    const val MAX_LENGTH = 64
    private const val LOWERCASE = "abcdefghijkmnopqrstuvwxyz"
    private const val UPPERCASE = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#$%&*-_=+?"

    /** Pelo menos um caractere de cada conjunto escolhido; caracteres ambíguos (l, I, O, 0, 1) ficam de fora. */
    fun generate(options: VaultPasswordOptions, random: SecureRandom = SecureRandom()): String {
        val sets = listOfNotNull(
            LOWERCASE.takeIf { options.lowercase },
            UPPERCASE.takeIf { options.uppercase },
            DIGITS.takeIf { options.digits },
            SYMBOLS.takeIf { options.symbols },
        )
        require(sets.isNotEmpty()) { "Escolha ao menos um tipo de caractere" }
        val length = options.length.coerceIn(MIN_LENGTH, MAX_LENGTH)
        val all = sets.joinToString("")
        val chars = sets.map { it[random.nextInt(it.length)] }.toMutableList()
        while (chars.size < length) chars += all[random.nextInt(all.length)]
        for (index in chars.lastIndex downTo 1) {
            val other = random.nextInt(index + 1)
            val swap = chars[index]
            chars[index] = chars[other]
            chars[other] = swap
        }
        return chars.joinToString("")
    }
}

/**
 * Chave de recuperação do backup: 256 bits + 2 bytes de verificação, em 11 grupos de 5 caracteres.
 * O verificador só detecta erro de digitação; não é segredo nem protege a chave.
 */
object VaultRecoveryKey {
    const val KEY_SIZE_BYTES = 32
    private const val CHECK_SIZE_BYTES = 2
    private const val GROUP_SIZE = 5
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun generate(random: SecureRandom = SecureRandom()): ByteArray = ByteArray(KEY_SIZE_BYTES).also(random::nextBytes)

    private fun check(key: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(key).copyOf(CHECK_SIZE_BYTES)

    fun encode(key: ByteArray): String {
        require(key.size == KEY_SIZE_BYTES) { "Chave de recuperação inválida" }
        val data = key + check(key)
        val text = StringBuilder()
        var buffer = 0
        var bits = 0
        for (byte in data) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                text.append(ALPHABET[(buffer shr bits) and 31])
            }
        }
        if (bits > 0) text.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return text.chunked(GROUP_SIZE).joinToString("-")
    }

    /** Aceita minúsculas, espaços e hífens, e as trocas comuns O→0 e I/L→1. */
    fun decode(text: String): ByteArray {
        val symbols = text.uppercase().filterNot { it == '-' || it.isWhitespace() }.map {
            when (it) {
                'O' -> '0'
                'I', 'L' -> '1'
                else -> it
            }
        }
        val expectedLength = ((KEY_SIZE_BYTES + CHECK_SIZE_BYTES) * 8 + 4) / 5
        require(symbols.size == expectedLength) { "A chave de recuperação está incompleta" }
        val data = ByteArray(KEY_SIZE_BYTES + CHECK_SIZE_BYTES)
        var buffer = 0
        var bits = 0
        var position = 0
        for (symbol in symbols) {
            val value = ALPHABET.indexOf(symbol)
            require(value >= 0) { "A chave de recuperação tem caracteres inválidos" }
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8 && position < data.size) {
                bits -= 8
                data[position++] = ((buffer shr bits) and 0xFF).toByte()
            }
        }
        val key = data.copyOf(KEY_SIZE_BYTES)
        require(check(key).contentEquals(data.copyOfRange(KEY_SIZE_BYTES, data.size))) {
            "A chave de recuperação não confere. Verifique se digitou corretamente."
        }
        return key
    }

    fun lastGroup(encoded: String): String = encoded.substringAfterLast('-')
}

data class VaultSyncInfo(val isEnabled: Boolean, val hasPendingChanges: Boolean)
