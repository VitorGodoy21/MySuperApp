package com.vfdeginformatica.mysuperapp.data.local.vault

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import com.vfdeginformatica.mysuperapp.domain.repository.VaultAuthRequiredException
import com.vfdeginformatica.mysuperapp.domain.repository.VaultKeyInvalidatedException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Embrulha a chave mestra do cofre com uma chave por conta que nunca sai do aparelho. */
interface VaultKeyWrapper {
    fun isDeviceSecure(): Boolean
    fun hasKey(userId: String): Boolean
    fun createKey(userId: String)
    fun wrap(userId: String, masterKey: ByteArray): ByteArray
    fun unwrap(userId: String, wrapped: ByteArray): ByteArray
    fun deleteKey(userId: String)
}

/**
 * Chave AES-256-GCM no Android Keystore, utilizável apenas por [AUTH_WINDOW_SECONDS] após o usuário
 * confirmar biometria forte ou a credencial do aparelho. Remover o bloqueio de tela invalida a
 * chave permanentemente.
 */
class KeystoreVaultKeyWrapper(private val context: Context) : VaultKeyWrapper {

    private val keyStore: KeyStore by lazy { KeyStore.getInstance(PROVIDER).apply { load(null) } }

    private fun alias(userId: String) = "vault_kek_$userId"

    override fun isDeviceSecure(): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    override fun hasKey(userId: String): Boolean =
        // Uma falha passageira do Keystore não é tratada como chave perdida; o desbloqueio mostra o erro.
        runCatching { keyStore.containsAlias(alias(userId)) }.getOrDefault(true)

    override fun createKey(userId: String) {
        val spec = KeyGenParameterSpec.Builder(
            alias(userId),
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(false)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(
                        AUTH_WINDOW_SECONDS,
                        KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    setUserAuthenticationValidityDurationSeconds(AUTH_WINDOW_SECONDS)
                }
            }
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    override fun wrap(userId: String, masterKey: ByteArray): ByteArray = guarded {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key(userId)) }
        val encrypted = cipher.doFinal(masterKey)
        byteArrayOf(FORMAT_VERSION) + cipher.iv + encrypted
    }

    override fun unwrap(userId: String, wrapped: ByteArray): ByteArray = guarded {
        check(wrapped.size > 1 + IV_SIZE_BYTES && wrapped[0] == FORMAT_VERSION) { "O arquivo de chave do cofre está corrompido" }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(userId), GCMParameterSpec(TAG_SIZE_BITS, wrapped, 1, IV_SIZE_BYTES))
        }
        cipher.doFinal(wrapped, 1 + IV_SIZE_BYTES, wrapped.size - 1 - IV_SIZE_BYTES)
    }

    override fun deleteKey(userId: String) {
        runCatching { keyStore.deleteEntry(alias(userId)) }
    }

    private fun key(userId: String): SecretKey =
        keyStore.getKey(alias(userId), null) as? SecretKey ?: throw VaultKeyInvalidatedException()

    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: KeyPermanentlyInvalidatedException) {
        throw VaultKeyInvalidatedException(e)
    } catch (e: UserNotAuthenticatedException) {
        throw VaultAuthRequiredException(e)
    } catch (e: GeneralSecurityException) {
        // Falhas que podem ser passageiras não são tratadas como perda da chave.
        throw IllegalStateException("Não foi possível acessar a chave do cofre. Tente novamente.", e)
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val FORMAT_VERSION: Byte = 1
        const val IV_SIZE_BYTES = 12
        const val TAG_SIZE_BITS = 128
        const val AUTH_WINDOW_SECONDS = 15
    }
}
