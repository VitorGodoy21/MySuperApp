package com.vfdeginformatica.mysuperapp.data.local.vault

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import com.vfdeginformatica.mysuperapp.domain.model.VaultAuthResult
import com.vfdeginformatica.mysuperapp.domain.model.VaultDocumentInfo
import com.vfdeginformatica.mysuperapp.domain.repository.VaultAuthenticator
import com.vfdeginformatica.mysuperapp.domain.repository.VaultDocuments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.resume

/**
 * Pede biometria ou a credencial do aparelho. Uma autenticação bem-sucedida libera a chave do
 * Keystore por alguns segundos; em Android 9 e 10 uma biometria fraca não a libera e o
 * desbloqueio pede o PIN, padrão ou senha.
 */
class BiometricVaultAuthenticator : VaultAuthenticator {

    override suspend fun authenticate(activity: FragmentActivity?): VaultAuthResult {
        if (activity == null) return VaultAuthResult.Failed("Não foi possível abrir a autenticação do aparelho")
        return withContext<VaultAuthResult>(Dispatchers.Main.immediate) {
            // Com a tela parando, o BiometricPrompt descarta o pedido sem chamar nenhum callback.
            if (activity.supportFragmentManager.isStateSaved ||
                !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) {
                return@withContext VaultAuthResult.Cancelled
            }
            suspendCancellableCoroutine<VaultAuthResult> { continuation ->
                val prompt = BiometricPrompt(
                    activity,
                    ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (continuation.isActive) continuation.resume(VaultAuthResult.Success)
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (!continuation.isActive) return
                            continuation.resume(
                                if (errorCode in CANCEL_CODES) VaultAuthResult.Cancelled
                                else VaultAuthResult.Failed(errString.toString()),
                            )
                        }
                    },
                )
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Abrir o cofre")
                    .setSubtitle("Confirme sua identidade para liberar a chave do cofre")
                    .setAllowedAuthenticators(allowedAuthenticators())
                    .setConfirmationRequired(false)
                    .build()
                continuation.invokeOnCancellation { runCatching { prompt.cancelAuthentication() } }
                try {
                    prompt.authenticate(info)
                } catch (e: Exception) {
                    if (continuation.isActive) {
                        continuation.resume(VaultAuthResult.Failed("Não foi possível abrir a autenticação do aparelho"))
                    }
                }
            }
        }
    }

    // BIOMETRIC_STRONG | DEVICE_CREDENTIAL só é aceito pelo BiometricPrompt a partir do Android 11.
    private fun allowedAuthenticators(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
        } else {
            Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
        }

    private companion object {
        val CANCEL_CODES = setOf(
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED,
        )
    }
}

class ContentVaultDocuments(private val context: Context) : VaultDocuments {

    override suspend fun describe(uri: String): VaultDocumentInfo = withContext(Dispatchers.IO) {
        val target = Uri.parse(uri)
        var name: String? = null
        var size: Long? = null
        context.contentResolver.query(
            target, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameColumn >= 0 && !cursor.isNull(nameColumn)) name = cursor.getString(nameColumn)
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn)
            }
        }
        VaultDocumentInfo(
            name = name ?: target.lastPathSegment ?: "Arquivo",
            mimeType = context.contentResolver.getType(target).orEmpty(),
            size = size,
        )
    }

    override suspend fun openInput(uri: String): InputStream = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(Uri.parse(uri)) ?: error("Não foi possível ler o arquivo escolhido")
    }

    override suspend fun openOutput(uri: String): OutputStream = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(Uri.parse(uri), "wt") ?: error("Não foi possível gravar no destino escolhido")
    }
}
