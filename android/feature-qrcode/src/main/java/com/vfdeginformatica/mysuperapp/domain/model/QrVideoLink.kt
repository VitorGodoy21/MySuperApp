package com.vfdeginformatica.mysuperapp.domain.model

import java.net.URI

/** Vídeo do YouTube reconhecido em um link colado pelo dono do QR Code. */
data class QrVideo(
    val id: String,
    /** Shorts são verticais; a página pública mostra o player em pé. */
    val isShort: Boolean = false,
) {
    val thumbnailUrl: String get() = "https://img.youtube.com/vi/$id/hqdefault.jpg"
    val watchUrl: String get() = "https://www.youtube.com/watch?v=$id"
}

/**
 * Reconhece links do YouTube: `watch?v=`, `youtu.be/`, `shorts/`, `live/` e `embed/`, com ou sem
 * `www.`/`m.`/`music.` e com parâmetros extras. A mesma regra existe na página pública
 * (`web/public/qr/index.html`, `parseYouTubeLink`); as duas devem aceitar e recusar os mesmos links.
 */
object QrVideoLink {
    const val MAX_LENGTH = 500
    const val INVALID_MESSAGE = "Informe um link de vídeo do YouTube (youtube.com ou youtu.be)"

    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val HOSTS = setOf("youtube.com", "youtube-nocookie.com")
    private val PATH_PREFIXES = setOf("shorts", "live", "embed", "v")

    fun parse(raw: String): QrVideo? {
        val text = raw.trim()
        if (text.isEmpty() || text.length > MAX_LENGTH || text.any { it.isWhitespace() }) return null
        val uri = runCatching { URI(if (text.contains("://")) text else "https://$text") }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")?.removePrefix("music.") ?: return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }

        val (id, isShort) = when {
            host == "youtu.be" -> segments.firstOrNull() to false
            host !in HOSTS -> return null
            segments.firstOrNull() == "watch" -> queryValue(uri.rawQuery, "v") to false
            segments.size >= 2 && segments[0] in PATH_PREFIXES -> segments[1] to (segments[0] == "shorts")
            else -> return null
        }
        return id?.takeIf(VIDEO_ID::matches)?.let { QrVideo(it, isShort) }
    }

    private fun queryValue(query: String?, name: String): String? =
        query?.split('&')?.firstNotNullOfOrNull { part ->
            val key = part.substringBefore('=')
            if (key == name && part.contains('=')) part.substringAfter('=') else null
        }
}
