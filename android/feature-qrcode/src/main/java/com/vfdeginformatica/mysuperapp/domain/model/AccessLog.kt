package com.vfdeginformatica.mysuperapp.domain.model

import java.util.Date

/**
 * Domain model representing a QR Code access log entry
 * Contains information about when and where a QR code was accessed
 */
data class AccessLog(
    val id: String,
    val qrCodeId: String,
    val timestamp: Date,
    val loggedAt: String = "",
    val latitude: Double?,
    val longitude: Double?,
    val city: String,
    val country: String,
    val userAgent: String,
    val language: String = "",
    val timeZone: String = "",
    val platform: String = "",
    val screenWidth: Int? = null,
    val screenHeight: Int? = null,
    val pageUrl: String = "",
    val pagePath: String = "",
    val referrer: String? = null,
    val scanId: String = "",
    val sessionId: String = "",
    val status: String = "",
    val method: String = "",
    val region: String = "",
    val utmSource: String? = null,
    val utmMedium: String? = null,
    val utmCampaign: String? = null,
    val source: String = "",
    /**
     * Regra de local manual que está sendo aplicada a esta leitura (ver `withManualLocation`).
     * Quando presente, latitude, longitude e cidade acima são os do local manual e os campos
     * `approx*` guardam a posição aproximada gravada pelo servidor.
     */
    val manualLocation: ScanLocationOverride? = null,
    val approxLatitude: Double? = null,
    val approxLongitude: Double? = null,
    val approxCity: String = "",
    val approxRegion: String = "",
    val approxCountry: String = ""
)

/**
 * Model for displaying access location information
 */
data class AccessLocation(
    val latitude: Double,
    val longitude: Double,
    val city: String,
    val country: String,
    val accessCount: Int = 1,
    val lastAccessTime: Date? = null
)

/**
 * Model for city-based access statistics
 */
data class CityAccessStatistics(
    val city: String,
    val country: String,
    val accessCount: Int,
    val lastAccessTime: Date? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
)

