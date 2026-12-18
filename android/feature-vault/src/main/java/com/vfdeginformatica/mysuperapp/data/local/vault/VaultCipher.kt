package com.vfdeginformatica.mysuperapp.data.local.vault

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.SeekableByteChannel

/** Cifra autenticada em streaming; os dados associados amarram o conteúdo à conta e ao item. */
interface VaultCipher {
    fun encrypting(target: OutputStream, associatedData: ByteArray): OutputStream
    fun decrypting(source: InputStream, associatedData: ByteArray): InputStream

    /** Leitura decifrada com posicionamento livre, segmento a segmento, sem decifrar o conteúdo inteiro. */
    fun seekableDecrypting(source: SeekableByteChannel, associatedData: ByteArray): SeekableByteChannel
}

fun interface VaultCipherFactory {
    fun create(masterKey: ByteArray): VaultCipher
}

/** AES-256-GCM com HKDF-SHA256 em segmentos de 1 MiB (mesmos parâmetros do modelo AES256_GCM_HKDF_1MB do Tink). */
object TinkVaultCipherFactory : VaultCipherFactory {
    const val KEY_SIZE_BYTES = 32
    private const val SEGMENT_SIZE_BYTES = 1024 * 1024

    override fun create(masterKey: ByteArray): VaultCipher {
        require(masterKey.size == KEY_SIZE_BYTES) { "Chave do cofre inválida" }
        val streaming = AesGcmHkdfStreaming(masterKey, "HmacSha256", KEY_SIZE_BYTES, SEGMENT_SIZE_BYTES, 0)
        return object : VaultCipher {
            override fun encrypting(target: OutputStream, associatedData: ByteArray): OutputStream =
                streaming.newEncryptingStream(target, associatedData)

            override fun decrypting(source: InputStream, associatedData: ByteArray): InputStream =
                streaming.newDecryptingStream(source, associatedData)

            override fun seekableDecrypting(source: SeekableByteChannel, associatedData: ByteArray): SeekableByteChannel =
                streaming.newSeekableDecryptingChannel(source, associatedData)
        }
    }
}
