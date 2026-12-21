package com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.DragState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocation
import com.vfdeginformatica.mysuperapp.domain.model.ScanLocationScope
import com.vfdeginformatica.mysuperapp.domain.model.locationKey
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.AccessLogMapEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.contract.LocationPickerState
import java.util.Locale

private val BrazilCenter = LatLng(-15.7942, -47.8822)
private val LocationPermissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/**
 * Escolha do local manual de uma leitura: busca por endereço e pino ajustável no mapa. O que for
 * salvo vira uma regra do QR, aplicada às leituras com a mesma posição aproximada ou a todas.
 */
@Composable
internal fun LocationPickerDialog(
    state: LocationPickerState,
    hasMapsApiKey: Boolean,
    onEvent: (AccessLogMapEvent) -> Unit,
) {
    val dismiss = { onEvent(AccessLogMapEvent.OnDismissLocationPicker) }
    val context = LocalContext.current
    // Qualquer uma das duas permissões basta: a aproximada dá um ponto de partida para ajustar.
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        onEvent(
            if (result.values.any { it }) AccessLogMapEvent.OnUseDeviceLocation else AccessLogMapEvent.OnLocationPermissionDenied
        )
    }
    val useDeviceLocation = {
        if (LocationPermissions.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
            onEvent(AccessLogMapEvent.OnUseDeviceLocation)
        } else {
            permissionRequest.launch(LocationPermissions)
        }
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = dismiss, enabled = !state.isSaving) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar")
                    }
                    Text("Local da leitura", style = MaterialTheme.typography.titleLarge)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = { onEvent(AccessLogMapEvent.OnLocationQueryChanged(it)) },
                        label = { Text("Endereço") },
                        placeholder = { Text("Rua, número, cidade") },
                        singleLine = true,
                        enabled = !state.isSaving,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onEvent(AccessLogMapEvent.OnSearchLocation) }),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onEvent(AccessLogMapEvent.OnSearchLocation) },
                        enabled = !state.isBusy
                    ) {
                        Text("Buscar")
                    }
                }
                // Para quem está no local e não sabe o endereço.
                OutlinedButton(
                    onClick = useDeviceLocation,
                    enabled = !state.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 8.dp)
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (state.isLocating) "Obtendo sua localização…" else "Usar minha localização",
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                if (state.isSearching || state.isLocating) {
                    LinearProgressIndicator(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                }
                state.message?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    if (hasMapsApiKey) {
                        PickerMap(state, onEvent)
                    } else {
                        Text(
                            text = "O mapa não está disponível neste aparelho. Busque pelo endereço para definir o local.",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp)
                        )
                    }
                }

                Column(
                    // Limitado e rolável: em telas pequenas as opções não podem esconder o mapa.
                    modifier = Modifier
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val latitude = state.latitude
                    val longitude = state.longitude
                    Text(
                        text = when {
                            latitude == null || longitude == null ->
                                "Busque um endereço ou toque no mapa para marcar o local."
                            state.address.isNotBlank() -> state.address
                            else -> "Ponto marcado no mapa"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (latitude != null && longitude != null) {
                        Text(
                            text = String.format(Locale.ROOT, "%.5f, %.5f", latitude, longitude) +
                                " • toque no mapa ou arraste o pino para ajustar",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("Vale para", style = MaterialTheme.typography.labelLarge)
                    val noPosition = state.log.locationKey == ScanLocation.KEY_NONE
                    ScopeOption(
                        selected = state.scope == ScanLocationScope.LOG,
                        enabled = !state.isSaving,
                        title = "Só esta leitura",
                        description = "As outras leituras continuam na posição aproximada.",
                        onSelect = { onEvent(AccessLogMapEvent.OnLocationScopeChanged(ScanLocationScope.LOG)) }
                    )
                    ScopeOption(
                        selected = state.scope == ScanLocationScope.APPROX,
                        enabled = !state.isSaving,
                        title = if (noPosition) "Leituras sem posição" else "Leituras com a mesma posição aproximada",
                        description = if (noPosition) {
                            "Todas as leituras deste QR que ficaram sem posição, antigas e novas."
                        } else {
                            "A posição pelo IP costuma ser a mesma para a cidade inteira: adesivos colados em " +
                                "lugares diferentes da mesma cidade apareceriam todos aqui."
                        },
                        onSelect = { onEvent(AccessLogMapEvent.OnLocationScopeChanged(ScanLocationScope.APPROX)) }
                    )
                    ScopeOption(
                        selected = state.scope == ScanLocationScope.ALL,
                        enabled = !state.isSaving,
                        title = "Todas as leituras deste QR",
                        description = "Use quando existe um único adesivo, fixo neste endereço.",
                        onSelect = { onEvent(AccessLogMapEvent.OnLocationScopeChanged(ScanLocationScope.ALL)) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = dismiss, enabled = !state.isSaving) { Text("Cancelar") }
                        Button(onClick = { onEvent(AccessLogMapEvent.OnSaveLocation) }, enabled = state.canSave) {
                            if (state.isSaving) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Salvar local")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeOption(selected: Boolean, enabled: Boolean, title: String, description: String, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.padding(end = 12.dp))
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PickerMap(state: LocationPickerState, onEvent: (AccessLogMapEvent) -> Unit) {
    val latitude = state.latitude
    val longitude = state.longitude
    val pin = if (latitude != null && longitude != null) LatLng(latitude, longitude) else null

    val cameraPositionState = rememberCameraPositionState {
        position = if (pin != null) CameraPosition.fromLatLngZoom(pin, 14f) else CameraPosition.fromLatLngZoom(BrazilCenter, 4f)
    }
    val markerState = remember { MarkerState(position = pin ?: BrazilCenter) }

    // O pino segue o estado (busca, toque no mapa); arrastar devolve a nova posição ao soltar.
    LaunchedEffect(pin) { if (pin != null) markerState.position = pin }
    LaunchedEffect(markerState.dragState) {
        if (markerState.dragState == DragState.END) {
            onEvent(AccessLogMapEvent.OnLocationPinMoved(markerState.position.latitude, markerState.position.longitude))
        }
    }
    // Só o resultado de uma busca leva a câmera até o pino; tocar no mapa não o tira do lugar.
    LaunchedEffect(state.cameraMoves) {
        if (state.cameraMoves > 0 && pin != null) {
            cameraPositionState.animate(CameraUpdateFactory.newLatLngZoom(pin, 17f))
        }
    }

    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraPositionState,
        onMapClick = { point ->
            if (!state.isSaving) onEvent(AccessLogMapEvent.OnLocationPinMoved(point.latitude, point.longitude))
        }
    ) {
        if (pin != null) {
            Marker(state = markerState, draggable = !state.isSaving, title = "Local da leitura")
        }
    }
}
