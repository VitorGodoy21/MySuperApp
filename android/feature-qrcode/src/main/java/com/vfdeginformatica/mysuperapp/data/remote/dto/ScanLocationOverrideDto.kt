package com.vfdeginformatica.mysuperapp.data.remote.dto

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationOverride
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationScope
import java.util.Date

/** Documento de `qrcodes/{qrId}/location_overrides/{key}`; o id é a chave da regra. */
@IgnoreExtraProperties
data class ScanLocationOverrideDto(
    @DocumentId var id: String = "",
    var scope: String = ScanLocationScope.APPROX.name,
    var latitude: Double = 0.0,
    var longitude: Double = 0.0,
    var address: String = "",
    var city: String = "",
    var region: String = "",
    var country: String = "",
    var approxLatitude: Double? = null,
    var approxLongitude: Double? = null,
    var approxCity: String = "",
    @ServerTimestamp var updatedAt: Date? = null,
)

fun ScanLocationOverrideDto.toModel(): ScanLocationOverride = ScanLocationOverride(
    key = id,
    scope = runCatching { ScanLocationScope.valueOf(scope) }.getOrDefault(ScanLocationScope.APPROX),
    latitude = latitude,
    longitude = longitude,
    address = address,
    city = city,
    region = region,
    country = country,
    approxLatitude = approxLatitude,
    approxLongitude = approxLongitude,
    approxCity = approxCity,
)

fun ScanLocationOverride.toDto(): ScanLocationOverrideDto = ScanLocationOverrideDto(
    id = key,
    scope = scope.name,
    latitude = latitude,
    longitude = longitude,
    address = address,
    city = city,
    region = region,
    country = country,
    approxLatitude = approxLatitude,
    approxLongitude = approxLongitude,
    approxCity = approxCity,
)
