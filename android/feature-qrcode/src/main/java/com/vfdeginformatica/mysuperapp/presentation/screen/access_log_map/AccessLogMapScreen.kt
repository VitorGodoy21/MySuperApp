package com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map

import android.content.Context
import android.content.pm.PackageManager

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import com.vfdeginformatica.mysuperapp.domain.model.AccessLog
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationScope
import com.vfdeginformatica.mysuperapp.domain.model.originalLatitude
import com.vfdeginformatica.mysuperapp.domain.model.originalLongitude
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.AccessLogMapEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.AccessLogMapUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.MapViewMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.text.SimpleDateFormat
import java.util.Locale

// ─── Formatters ──────────────────────────────────────────────────────────────

private const val MapsApiKeyMetadataName = "com.google.android.geo.API_KEY"
private const val MapsApiKeyPlaceholder = "\${MAPS_API_KEY}"

private fun formatLoggedAt(raw: String): String {
    if (raw.isBlank()) return "—"

    return try {
        DateTimeFormatter
            .ofPattern("dd-MM-yyyy HH:mm", Locale.getDefault())
            .withZone(ZoneId.systemDefault())
            .format(Instant.parse(raw))
    } catch (e: Exception) {
        raw
    }
}

private fun formatTimestamp(date: java.util.Date?): String {
    if (date == null) return "—"
    return SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.getDefault()).format(date)
}

private fun formatAccessSource(source: String): String = when (source.lowercase(Locale.ROOT)) {
    "nfc" -> "NFC"
    "qr" -> "QR Code"
    else -> "—"
}

/**
 * Short label used for the per-log source badge (list items).
 * Logs without a recorded source predate NFC support and are treated as QR accesses.
 */
private fun formatAccessSourceBadge(source: String): String = when (source.lowercase(Locale.ROOT)) {
    "nfc" -> "NFC"
    else -> "QR"
}

internal fun Context.hasConfiguredMapsApiKey(): Boolean {
    val appInfo = try {
        packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
    } catch (_: PackageManager.NameNotFoundException) {
        return false
    }

    val mapsApiKey = appInfo.metaData?.getString(MapsApiKeyMetadataName)?.trim().orEmpty()
    return mapsApiKey.isNotEmpty() && mapsApiKey != MapsApiKeyPlaceholder
}

// ─── Root Screen ─────────────────────────────────────────────────────────────

@Composable
fun AccessLogMapScreen(
    uiState: AccessLogMapUiState,
    onEvent: (AccessLogMapEvent) -> Unit,
    qrCodeId: String,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    LaunchedEffect(qrCodeId) {
        onEvent(AccessLogMapEvent.OnLoadAccessLogs(qrCodeId))
    }

    // Detail bottom sheet
    if (uiState.selectedLog != null) {
        LogDetailBottomSheet(
            log = uiState.selectedLog,
            isRemovingLocation = uiState.isRemovingLocation,
            onDismiss = { onEvent(AccessLogMapEvent.OnClearSelectedLog) },
            onEditLocation = { onEvent(AccessLogMapEvent.OnEditLocation(uiState.selectedLog)) },
            onRemoveLocation = { onEvent(AccessLogMapEvent.OnRemoveManualLocation(uiState.selectedLog)) }
        )
    }

    // Escolha do local manual de uma leitura
    uiState.locationPicker?.let { picker ->
        val context = LocalContext.current
        LocationPickerDialog(
            state = picker,
            hasMapsApiKey = remember(context) { context.hasConfiguredMapsApiKey() },
            onEvent = onEvent
        )
    }

    when {
        uiState.isLoading -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }

        uiState.errorMessage.isNotEmpty() && uiState.accessLogs.isEmpty() -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = "No data",
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = uiState.errorMessage,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }

        uiState.viewMode == MapViewMode.MAP -> {
            MapViewContent(uiState, onEvent, contentPadding, modifier)
        }

        uiState.viewMode == MapViewMode.CITY_LIST -> {
            CityListViewContent(uiState, onEvent, contentPadding, modifier)
        }

        uiState.viewMode == MapViewMode.LOG_LIST -> {
            LogListViewContent(uiState, onEvent, qrCodeId, contentPadding, modifier)
        }
    }
}

// ─── Map View ────────────────────────────────────────────────────────────────

@Composable
private fun MapViewContent(
    uiState: AccessLogMapUiState,
    onEvent: (AccessLogMapEvent) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasMapsApiKey = remember(context) { context.hasConfiguredMapsApiKey() }
    val filteredLogs = if (uiState.selectedCity != null) {
        uiState.accessLogs.filter { it.city.equals(uiState.selectedCity, ignoreCase = true) }
    } else {
        uiState.accessLogs
    }

    val logsWithLocation = filteredLogs.filter { it.latitude != null && it.longitude != null }

    val cameraPositionState = rememberCameraPositionState {
        position = if (logsWithLocation.isNotEmpty()) {
            val firstLog = logsWithLocation.first()
            CameraPosition.fromLatLngZoom(
                LatLng(firstLog.latitude!!, firstLog.longitude!!),
                11f
            )
        } else {
            CameraPosition.fromLatLngZoom(LatLng(-15.7942, -47.8822), 4f)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (hasMapsApiKey) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState
            ) {
                logsWithLocation.forEach { log ->
                    val manual = log.manualLocation
                    Marker(
                        state = MarkerState(position = LatLng(log.latitude!!, log.longitude!!)),
                        title = manual?.address?.ifBlank { null } ?: log.city,
                        snippet = if (manual != null) {
                            "Local definido por você - ${log.timestamp}"
                        } else {
                            "${log.country} - ${log.timestamp}"
                        },
                        // Leituras no local manual têm outra cor; tocar no balão abre os detalhes.
                        icon = BitmapDescriptorFactory.defaultMarker(
                            if (manual != null) BitmapDescriptorFactory.HUE_AZURE else BitmapDescriptorFactory.HUE_RED
                        ),
                        onInfoWindowClick = { onEvent(AccessLogMapEvent.OnSelectLog(log)) }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    start = 8.dp,
                    end = 8.dp
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onEvent(AccessLogMapEvent.OnToggleViewMode) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Menu,
                        contentDescription = "List view",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cidades")
                }

                Button(
                    onClick = { onEvent(AccessLogMapEvent.OnShowLogList) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.List,
                        contentDescription = "Logs",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Logs")
                }

                if (uiState.selectedCity != null) {
                    IconButton(
                        onClick = { onEvent(AccessLogMapEvent.OnClearCityFilter) },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear filter",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (uiState.selectedCity != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cidade: ${uiState.selectedCity}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                            val count = filteredLogs.size
                            Text(
                                text = "$count acesso${if (count != 1) "s" else ""}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        when {
            !hasMapsApiKey -> {
                MapStatusCard(
                    title = "Google Maps não configurado",
                    message = "Defina MAPS_API_KEY em android/local.properties para carregar o mapa.",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp)
                )
            }

            filteredLogs.isEmpty() -> {
                MapStatusCard(
                    title = "Nenhum acesso encontrado",
                    message = if (uiState.selectedCity != null) {
                        "Nao ha acessos para a cidade selecionada."
                    } else {
                        "Ainda nao existem acessos registrados para este QR Code."
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp)
                )
            }

            logsWithLocation.isEmpty() -> {
                MapStatusCard(
                    title = "Sem coordenadas para exibir",
                    message = "Os acessos carregados nao possuem latitude e longitude, entao nenhum pin pode ser exibido no mapa.",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp)
                )
            }
        }

        if (logsWithLocation.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.9f)
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = contentPadding.calculateBottomPadding() + 16.dp
                    ),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Total de Acessos: ${logsWithLocation.size}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Cidades: ${uiState.cityStatistics.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun MapStatusCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(0.9f),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─── City List View ──────────────────────────────────────────────────────────

@Composable
private fun CityListViewContent(
    uiState: AccessLogMapUiState,
    onEvent: (AccessLogMapEvent) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.primary)
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Acessos por Cidade",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Total: ${uiState.cityStatistics.size} cidades",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }

            IconButton(onClick = { onEvent(AccessLogMapEvent.OnShowLogList) }) {
                Icon(
                    imageVector = Icons.Default.List,
                    contentDescription = "Logs",
                    tint = MaterialTheme.colorScheme.onPrimary
                )
            }

            IconButton(onClick = { onEvent(AccessLogMapEvent.OnToggleViewMode) }) {
                Icon(
                    imageVector = Icons.Default.Map,
                    contentDescription = "Map view",
                    tint = MaterialTheme.colorScheme.onPrimary
                )
            }
        }

        AccessSourceSummary(
            qrCount = uiState.qrAccessCount,
            nfcCount = uiState.nfcAccessCount,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        )

        if (uiState.cityStatistics.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nenhuma cidade encontrada")
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(uiState.cityStatistics) { cityStat ->
                    CityStatisticCard(
                        cityStat = cityStat,
                        isSelected = cityStat.city == uiState.selectedCity,
                        onSelect = {
                            onEvent(AccessLogMapEvent.OnSelectCity(cityStat.city))
                            onEvent(AccessLogMapEvent.OnToggleViewMode)
                        }
                    )
                }
            }
        }
    }
}

// ─── Access Source Summary ───────────────────────────────────────────────────

/**
 * Panorama geral mostrando quantos acessos vieram de QR Code e quantos vieram de NFC.
 */
@Composable
private fun AccessSourceSummary(
    qrCount: Int,
    nfcCount: Int,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AccessSourceSummaryItem(label = "QR Code", count = qrCount)
            Spacer(modifier = Modifier.width(16.dp))
            AccessSourceSummaryItem(label = "NFC", count = nfcCount)
        }
    }
}

@Composable
private fun AccessSourceSummaryItem(label: String, count: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

// ─── Log List View ───────────────────────────────────────────────────────────

@Composable
private fun LogListViewContent(
    uiState: AccessLogMapUiState,
    onEvent: (AccessLogMapEvent) -> Unit,
    qrCodeId: String,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier
) {
    var logToDelete by remember { mutableStateOf<AccessLog?>(null) }

    // Confirmation dialog
    if (logToDelete != null) {
        AlertDialog(
            onDismissRequest = { logToDelete = null },
            title = { Text("Excluir log") },
            text = {
                Text("Deseja excluir o log\n${logToDelete!!.scanId.ifEmpty { logToDelete!!.id }}?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEvent(AccessLogMapEvent.OnDeleteLog(qrCodeId, logToDelete!!.id))
                        logToDelete = null
                    }
                ) {
                    Text("Excluir", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { logToDelete = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.primary)
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Logs de Acesso",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Total: ${uiState.accessLogs.size} registros",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
            IconButton(onClick = { onEvent(AccessLogMapEvent.OnToggleViewMode) }) {
                Icon(
                    imageVector = Icons.Default.Map,
                    contentDescription = "Voltar ao mapa",
                    tint = MaterialTheme.colorScheme.onPrimary
                )
            }
        }

        AccessSourceSummary(
            qrCount = uiState.qrAccessCount,
            nfcCount = uiState.nfcAccessCount,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        )

        if (uiState.isDeleting) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        if (uiState.accessLogs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nenhum log encontrado")
            }
        } else {
            val sortedLogs = remember(uiState.accessLogs) {
                uiState.accessLogs.sortedByDescending {
                    it.loggedAt.ifEmpty {
                        it.timestamp.toInstant().toString()
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = 8.dp,
                    vertical = 8.dp
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(sortedLogs, key = { it.id }) { log ->
                    LogListItem(
                        log = log,
                        onClick = { onEvent(AccessLogMapEvent.OnSelectLog(log)) },
                        onDelete = { logToDelete = log }
                    )
                }
            }
        }
    }
}

@Composable
private fun LogListItem(
    log: AccessLog,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = log.scanId.ifEmpty { log.id },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    AccessSourceBadge(source = log.source)
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formatLoggedAt(log.loggedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Spacer(modifier = Modifier.height(2.dp))
                val manual = log.manualLocation
                Text(
                    text = if (manual != null) {
                        "Local definido por você: " + manual.address.ifBlank { log.city.ifEmpty { "ponto no mapa" } }
                    } else {
                        "${log.city.ifEmpty { "—" }}, ${log.country.ifEmpty { "—" }}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (manual != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Excluir log",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun AccessSourceBadge(source: String) {
    val isNfc = source.equals("nfc", ignoreCase = true)
    Text(
        text = formatAccessSourceBadge(source),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = if (isNfc) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .background(
                color = if (isNfc) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.small
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

// ─── Log Detail Bottom Sheet ─────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogDetailBottomSheet(
    log: AccessLog,
    isRemovingLocation: Boolean,
    onDismiss: () -> Unit,
    onEditLocation: () -> Unit,
    onRemoveLocation: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "Detalhes do Acesso",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            DetailSection(title = "Identificação") {
                DetailRow("Origem", formatAccessSource(log.source))
                DetailRow("Scan ID", log.scanId.ifEmpty { "—" })
                DetailRow("Session ID", log.sessionId.ifEmpty { "—" })
                DetailRow("Doc ID", log.id.ifEmpty { "—" })
                DetailRow("QR Code ID", log.qrCodeId.ifEmpty { "—" })
                DetailRow("Status", log.status.ifEmpty { "—" })
            }

            DetailSection(title = "Data e Hora") {
                DetailRow("loggedAt", formatLoggedAt(log.loggedAt))
                DetailRow("timestamp", formatTimestamp(log.timestamp))
            }

            val manual = log.manualLocation
            if (manual != null) {
                DetailSection(title = "Local definido por você") {
                    DetailRow("Endereço", manual.address.ifBlank { "Ponto marcado no mapa" })
                    DetailRow("Latitude", manual.latitude.toString())
                    DetailRow("Longitude", manual.longitude.toString())
                    DetailRow(
                        "Vale para",
                        when (manual.scope) {
                            ScanLocationScope.LOG -> "Só esta leitura"
                            ScanLocationScope.APPROX -> "Leituras deste QR com a mesma posição aproximada"
                            ScanLocationScope.ALL -> "Todas as leituras deste QR"
                        }
                    )
                }
            }

            DetailSection(title = if (manual != null) "Posição aproximada (pelo IP)" else "Localização") {
                DetailRow("Cidade", (if (manual != null) log.approxCity else log.city).ifEmpty { "—" })
                DetailRow("Região", (if (manual != null) log.approxRegion else log.region).ifEmpty { "—" })
                DetailRow("País", (if (manual != null) log.approxCountry else log.country).ifEmpty { "—" })
                DetailRow("Latitude", log.originalLatitude?.toString() ?: "—")
                DetailRow("Longitude", log.originalLongitude?.toString() ?: "—")
                DetailRow("Método", log.method.ifEmpty { "—" })
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onEditLocation, enabled = !isRemovingLocation) {
                    Text(if (manual != null) "Alterar local" else "Definir local manualmente")
                }
                if (manual != null) {
                    TextButton(onClick = onRemoveLocation, enabled = !isRemovingLocation) {
                        Text("Remover local manual", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            DetailSection(title = "Dispositivo") {
                DetailRow("Plataforma", log.platform.ifEmpty { "—" })
                DetailRow("Idioma", log.language.ifEmpty { "—" })
                DetailRow("Fuso Horário", log.timeZone.ifEmpty { "—" })
                DetailRow(
                    "Resolução",
                    if (log.screenWidth != null && log.screenHeight != null) "${log.screenWidth} × ${log.screenHeight}" else "—"
                )
                DetailRow("User Agent", log.userAgent.ifEmpty { "—" })
            }

            DetailSection(title = "Página") {
                DetailRow("URL", log.pageUrl.ifEmpty { "—" })
                DetailRow("Path", log.pagePath.ifEmpty { "—" })
                DetailRow("Referrer", log.referrer ?: "—")
                DetailRow("UTM Source", log.utmSource ?: "—")
                DetailRow("UTM Medium", log.utmMedium ?: "—")
                DetailRow("UTM Campaign", log.utmCampaign ?: "—")
            }
        }
    }
}

@Composable
private fun DetailSection(
    title: String,
    content: @Composable () -> Unit
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
    )
    Divider()
    Spacer(modifier = Modifier.height(4.dp))
    content()
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

// ─── City Card ───────────────────────────────────────────────────────────────

@Composable
private fun CityStatisticCard(
    cityStat: com.vfdeginformatica.mysuperapp.domain.model.CityAccessStatistics,
    isSelected: Boolean = false,
    onSelect: () -> Unit = {}
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = "City",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Column {
                        Text(
                            text = cityStat.city,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = cityStat.country,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (cityStat.lastAccessTime != null) {
                    Text(
                        text = "Último acesso: ${cityStat.lastAccessTime}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Card(
                modifier = Modifier.padding(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(
                    text = "${cityStat.accessCount}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(8.dp),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
