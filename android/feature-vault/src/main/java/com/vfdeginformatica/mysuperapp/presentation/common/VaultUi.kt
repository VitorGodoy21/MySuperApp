package com.vfdeginformatica.mysuperapp.presentation.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.text.DateFormat
import java.util.Date
import java.util.Locale

fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return null
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/** Telas do cofre abertas ao mesmo tempo (durante transições) compartilham a mesma marca de janela. */
private object VaultSecureWindowCounter {
    var count = 0
}

/** Impede capturas de tela e a miniatura nos apps recentes enquanto uma tela do cofre está visível. */
@Composable
fun VaultSecureWindow() {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        val window = activity?.window
        if (window != null && VaultSecureWindowCounter.count++ == 0) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (window != null && --VaultSecureWindowCounter.count == 0) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

fun formatVaultSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale("pt", "BR"), "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(Locale("pt", "BR"), "%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format(Locale("pt", "BR"), "%.2f GB", bytes / (1024.0 * 1024 * 1024))
}

fun formatVaultDate(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale("pt", "BR")).format(Date(millis))

private const val MAX_IMAGE_SIDE = 2048

private fun decodeVaultImage(bytes: ByteArray): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val largest = maxOf(info.size.width, info.size.height)
            var sample = 1
            while (largest / sample > MAX_IMAGE_SIDE) sample *= 2
            decoder.setTargetSampleSize(sample)
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_IMAGE_SIDE) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}.getOrNull()

/** Decodifica a imagem só em memória; nada é gravado em disco nem em cache de imagens. */
@Composable
fun VaultImage(bytes: ByteArray, modifier: Modifier = Modifier) {
    val state by produceState<Pair<Boolean, ImageBitmap?>>(false to null, bytes) {
        value = true to withContext(Dispatchers.Default) { decodeVaultImage(bytes)?.asImageBitmap() }
    }
    val (loaded, bitmap) = state
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            !loaded -> CircularProgressIndicator()
            bitmap == null -> Text("Não foi possível exibir esta imagem")
            else -> Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
        }
    }
}

/** Páginas de um PDF já decifrado em [path] (cópia temporária privada do app). */
@Composable
fun VaultPdfPages(path: String, modifier: Modifier = Modifier) {
    val renderer = remember(path) {
        runCatching { PdfRenderer(ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull()
    }
    // O PdfRenderer só aceita uma página aberta por vez, e fechar durante uma renderização falha.
    val mutex = remember(renderer) { Mutex() }
    DisposableEffect(renderer) {
        onDispose {
            if (renderer != null) {
                CoroutineScope(Dispatchers.Default).launch { mutex.withLock { runCatching { renderer.close() } } }
            }
        }
    }
    if (renderer == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Não foi possível abrir este PDF. Exporte para visualizar em outro app.", Modifier.padding(24.dp))
        }
        return
    }
    BoxWithConstraints(modifier) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceIn(1, 2000)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(renderer.pageCount) { index ->
                val page by produceState<ImageBitmap?>(null, index, widthPx) {
                    value = withContext(Dispatchers.Default) {
                        mutex.withLock {
                            runCatching {
                                renderer.openPage(index).use { page ->
                                    val height = (widthPx.toFloat() / page.width * page.height).toInt().coerceAtLeast(1)
                                    Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888).also {
                                        it.eraseColor(Color.WHITE)
                                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    }.asImageBitmap()
                                }
                            }.getOrNull()
                        }
                    }
                }
                val bitmap = page
                if (bitmap == null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.7f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                } else {
                    Image(bitmap, contentDescription = "Página ${index + 1}", modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                }
            }
        }
    }
}
