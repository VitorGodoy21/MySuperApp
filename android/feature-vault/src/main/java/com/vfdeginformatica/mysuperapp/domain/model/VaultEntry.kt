package com.vfdeginformatica.mysuperapp.domain.model

import java.text.Normalizer

enum class VaultEntryType { FILE, NOTE }

enum class VaultPreviewKind { IMAGE, TEXT, PDF, VIDEO, NONE }

enum class VaultFilter { ALL, FILES, NOTES }

/** Item do cofre. Tudo aqui vive só no índice cifrado do aparelho; nada vai ao backend. */
data class VaultEntry(
    val id: String,
    val type: VaultEntryType,
    val name: String,
    val mimeType: String = "",
    val size: Long = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** Pasta em que o item está; `null` = raiz. */
    val folderId: String? = null,
) {
    val previewKind: VaultPreviewKind
        get() {
            val mime = mimeType.lowercase()
            val extension = name.substringAfterLast('.', "").lowercase()
            return when {
                type == VaultEntryType.NOTE -> VaultPreviewKind.TEXT
                mime == "application/pdf" || extension == "pdf" -> VaultPreviewKind.PDF
                mime in IMAGE_MIMES || extension in IMAGE_EXTENSIONS -> VaultPreviewKind.IMAGE
                mime.startsWith("video/") || extension in VIDEO_EXTENSIONS -> VaultPreviewKind.VIDEO
                mime.startsWith("text/") || mime in TEXT_MIMES || extension in TEXT_EXTENSIONS -> VaultPreviewKind.TEXT
                else -> VaultPreviewKind.NONE
            }
        }

    companion object {
        const val MAX_NAME_LENGTH = 120
        const val MAX_NOTE_LENGTH = 100_000

        private val IMAGE_MIMES = setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/bmp")
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
        private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mkv", "webm", "3gp", "mov")
        private val TEXT_MIMES = setOf("application/json", "application/xml")
        private val TEXT_EXTENSIONS = setOf("txt", "md", "csv", "json", "xml", "log")

        /** Nome exibível: sem separadores de caminho nem caracteres de controle. */
        fun cleanName(raw: String): String =
            raw.map { if (it == '/' || it == '\\' || it.isISOControl()) ' ' else it }
                .joinToString("")
                .trim()
                .take(MAX_NAME_LENGTH)
    }
}

sealed interface VaultStatus {
    /** Sem conta logada. */
    data object NoAccount : VaultStatus

    /** O aparelho não tem PIN, padrão ou senha; o cofre não pode existir. */
    data object DeviceNotSecure : VaultStatus
    data object NotCreated : VaultStatus
    data object Locked : VaultStatus
    data object Unlocked : VaultStatus

    /** A chave do Keystore foi perdida (ex.: bloqueio de tela removido); os dados não abrem mais. */
    data object Invalidated : VaultStatus
}

sealed interface VaultAuthResult {
    data object Success : VaultAuthResult
    data object Cancelled : VaultAuthResult
    data class Failed(val message: String) : VaultAuthResult
}

data class VaultDocumentInfo(val name: String, val mimeType: String, val size: Long?)

data class VaultImportProgress(val index: Int, val total: Int, val name: String, val bytes: Long, val size: Long?)

data class VaultImportSummary(val imported: Int, val failed: List<String>, val lastError: String? = null)

/** Conteúdo decifrado pronto para exibição; nunca é persistido fora do cofre, exceto o PDF temporário. */
sealed interface VaultPreview {
    class Image(val bytes: ByteArray) : VaultPreview
    data class Text(val text: String) : VaultPreview
    data class Pdf(val path: String) : VaultPreview

    /** O vídeo é decifrado aos poucos pelo player; nada é carregado nem gravado aqui. */
    data object Video : VaultPreview
    data class Unavailable(val reason: String?) : VaultPreview
}

/** Chave de busca e ordenação: sem acentos e em minúsculas. */
internal fun String.vaultSearchKey(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

fun List<VaultEntry>.filterVault(query: String, filter: VaultFilter): List<VaultEntry> {
    val key = query.trim().vaultSearchKey()
    return filter { entry ->
        when (filter) {
            VaultFilter.ALL -> true
            VaultFilter.FILES -> entry.type == VaultEntryType.FILE
            VaultFilter.NOTES -> entry.type == VaultEntryType.NOTE
        } && (key.isEmpty() || entry.name.vaultSearchKey().contains(key))
    }.sortedByDescending { it.updatedAt }
}
