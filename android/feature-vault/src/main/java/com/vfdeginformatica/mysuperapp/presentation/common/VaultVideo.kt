package com.vfdeginformatica.mysuperapp.presentation.common

import android.net.Uri
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSeekableContent
import java.io.IOException
import kotlin.math.min

/**
 * Fonte de dados do player: lê o vídeo já decifrado direto do cofre, na posição pedida. Nenhuma
 * cópia em claro é gravada; só os trechos em reprodução passam pela memória.
 */
@OptIn(UnstableApi::class)
class VaultDataSource(private val openContent: () -> VaultSeekableContent) : BaseDataSource(false) {
    private var content: VaultSeekableContent? = null
    private var uri: Uri? = null
    private var position = 0L
    private var remaining = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val source = try {
            openContent()
        } catch (e: Exception) {
            throw IOException(e.message ?: "Não foi possível abrir o vídeo", e)
        }
        content = source
        uri = dataSpec.uri
        if (dataSpec.position > source.size) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        position = dataSpec.position
        val available = source.size - position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) available else min(dataSpec.length, available)
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val source = content ?: throw IOException("O vídeo não está aberto")
        val read = source.read(position, buffer, offset, min(length.toLong(), remaining).toInt())
        if (read < 0) return C.RESULT_END_OF_INPUT
        position += read
        remaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        try {
            content?.close()
        } finally {
            content = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }
}

/**
 * Player de um vídeo do cofre. [openContent] é chamado numa thread do player a cada abertura ou
 * salto. O player e a leitura decifrada são liberados quando o composable sai da tela.
 */
@OptIn(UnstableApi::class)
@Composable
fun VaultVideoPlayer(fileName: String, openContent: () -> VaultSeekableContent, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val open = rememberUpdatedState(openContent)
    var failed by remember { mutableStateOf(false) }
    val player = remember {
        // A extensão ajuda o player a reconhecer o formato; o nome do arquivo não é usado.
        val extension = fileName.substringAfterLast('.', "").filter { it.isLetterOrDigit() }.lowercase()
        val item = MediaItem.fromUri(Uri.parse("vault://video/content" + if (extension.isEmpty()) "" else ".$extension"))
        val sources = DataSource.Factory { VaultDataSource { open.value() } }
        ExoPlayer.Builder(context).build().apply {
            setMediaSource(ProgressiveMediaSource.Factory(sources).createMediaSource(item))
            prepare()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }

    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (failed) {
            Text(
                "Não foi possível reproduzir este vídeo. O formato pode não ser suportado pelo aparelho; " +
                    "exporte para abrir em outro app.",
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )
        } else {
            AndroidView(
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        this.player = player
                        keepScreenOn = true
                        // A superfície do vídeo também fica fora de capturas e gravações de tela.
                        (videoSurfaceView as? SurfaceView)?.setSecure(true)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
