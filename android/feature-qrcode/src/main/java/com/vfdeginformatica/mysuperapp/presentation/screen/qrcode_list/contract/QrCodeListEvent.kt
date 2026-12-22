package com.vfdeginformatica.mysuperapp.presentation.screen.qrcode_list.contract

import android.net.Uri
import com.vfdeginformatica.mysuperapp.domain.model.QrCode
import com.vfdeginformatica.mysuperapp.domain.model.QrCodeType
import com.vfdeginformatica.mysuperapp.domain.model.SpotifyTarget

sealed interface QrCodeListEvent {
    data class OnSelectQrCode(val qrCode: QrCode) : QrCodeListEvent
    data class OnCreateQrCode(
        val type: QrCodeType,
        val identifier: String,
        /** URL digitada no diálogo: destino do redirect ou, no tipo VIDEO, o link do YouTube. */
        val redirectUrl: String = "",
        val text: String = "",
        val imageUri: Uri? = null,
        val spotifyTarget: SpotifyTarget? = null
    ) : QrCodeListEvent
}
