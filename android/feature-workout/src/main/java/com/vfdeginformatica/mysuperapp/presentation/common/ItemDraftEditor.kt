package com.vfdeginformatica.mysuperapp.presentation.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.vfdeginformatica.mysuperapp.domain.model.WorkoutItem
import com.vfdeginformatica.mysuperapp.domain.model.WorkoutSet
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_detail.contract.ItemDraft
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_detail.contract.SetDraft
import java.math.BigDecimal
import java.util.Locale

/**
 * Shared prescription (séries/repetições/carga/descanso/observação) editing logic used by the
 * workout edit screen and the read-only workout view.
 */
const val MAX_REPS_LENGTH = 10
const val MAX_ITEM_NOTES_LENGTH = 100

fun WorkoutItem.toItemDraft(): ItemDraft = ItemDraft(
    sets = sets?.toString().orEmpty(),
    reps = reps.orEmpty(),
    loadKg = loadKg?.let { formatDraftKg(it) }.orEmpty(),
    restSeconds = restSeconds?.toString().orEmpty(),
    notes = notes,
    individualSets = individualSets?.map { SetDraft(it.reps.toString(), formatDraftKg(it.loadKg)) },
)

fun sanitizeItemDraft(draft: ItemDraft): ItemDraft = ItemDraft(
    sets = sanitizeIntInput(draft.sets, maxDigits = 3),
    reps = draft.reps.take(MAX_REPS_LENGTH),
    loadKg = sanitizeDecimalInput(draft.loadKg, maxDecimals = 2, maxIntDigits = 3),
    restSeconds = sanitizeIntInput(draft.restSeconds, maxDigits = 3),
    notes = draft.notes.take(MAX_ITEM_NOTES_LENGTH),
    individualSets = draft.individualSets,
)

private val repsPattern = Regex("[0-9]{1,3}")
private val loadPattern = Regex("[0-9]{1,3}([,.][0-9]{1,2})?")

private fun SetDraft.validReps() = repsPattern.matches(reps) && (reps.toIntOrNull() ?: 0) > 0
private fun SetDraft.validLoad() = loadPattern.matches(loadKg) && parseDecimal(loadKg) != null

fun ItemDraft.hasValidSets(): Boolean = individualSets.orEmpty().all { it.validReps() && it.validLoad() }

internal fun adjustReps(value: String, delta: Int): String? {
    val number = value.toIntOrNull()?.takeIf { repsPattern.matches(value) && it in 1..999 } ?: return null
    return (number + delta).takeIf { it in 1..999 }?.toString()
}

internal fun adjustLoad(value: String, delta: Int): String? {
    if (!loadPattern.matches(value)) return null
    val current = BigDecimal(value.replace(',', '.'))
    val adjusted = current.add(BigDecimal.valueOf(delta.toLong()))
        .max(BigDecimal.ZERO).min(BigDecimal("999.99"))
    if (adjusted.compareTo(current) == 0) return null
    return adjusted.stripTrailingZeros().toPlainString().replace('.', ',')
}

fun WorkoutItem.applyDraft(draft: ItemDraft): WorkoutItem = copy(
    restSeconds = draft.restSeconds.trim().toIntOrNull(),
    notes = draft.notes.trim(),
    individualSets = draft.individualSets?.map {
        WorkoutSet(requireNotNull(it.reps.toIntOrNull()), requireNotNull(parseDecimal(it.loadKg)))
    },
)

private fun formatDraftKg(value: Double): String {
    val text = if (value % 1.0 == 0.0) String.format(Locale.ROOT, "%.0f", value)
    else String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
    return text.replace('.', ',')
}

@Composable
fun ItemDraftDialog(
    exerciseName: String,
    draft: ItemDraft,
    onDraftChanged: (ItemDraft) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isSaving: Boolean = false,
) {
    var editing by remember { mutableStateOf(false) }
    var showLegacy by remember { mutableStateOf(false) }
    val hasLegacy = draft.sets.isNotBlank() || draft.reps.isNotBlank() || draft.loadKg.isNotBlank()
    AlertDialog(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(exerciseName, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { editing = !editing }, enabled = !isSaving) {
                    Text(if (editing) "Concluir" else "Editar")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (draft.individualSets.isNullOrEmpty()) {
                    Text("Nenhuma série individual configurada.", style = MaterialTheme.typography.bodyMedium)
                }
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val fontScale = LocalDensity.current.fontScale
                    val compact = maxWidth >= 292.dp && fontScale <= 1.15f
                    Column {
                        if (compact && !draft.individualSets.isNullOrEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Nº", modifier = Modifier.width(26.dp), style = MaterialTheme.typography.labelSmall)
                                Text("Reps", modifier = Modifier.width(126.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                                Text("kg", modifier = Modifier.width(140.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        draft.individualSets.orEmpty().forEachIndexed { index, set ->
                            fun change(updated: SetDraft) {
                                onDraftChanged(draft.copy(individualSets = draft.individualSets.orEmpty()
                                    .mapIndexed { i, current -> if (i == index) updated else current }))
                            }
                            @Composable fun Reps() {
                                SetValueControl(
                                    label = "Repetições", value = set.reps, index = index,
                                    keyboardType = KeyboardType.Number, enabled = !isSaving,
                                    isError = set.reps.isNotBlank() && !set.validReps(),
                                    onValueChange = { change(set.copy(reps = it)) },
                                    adjust = ::adjustReps,
                                    valueWidth = (46 * if (compact) 1f else fontScale.coerceIn(1f, 2f)).dp,
                                )
                            }
                            @Composable fun Load() {
                                SetValueControl(
                                    label = "Peso (kg)", value = set.loadKg, index = index,
                                    keyboardType = KeyboardType.Decimal, enabled = !isSaving,
                                    isError = set.loadKg.isNotBlank() && !set.validLoad(),
                                    onValueChange = { change(set.copy(loadKg = it)) },
                                    adjust = ::adjustLoad,
                                    valueWidth = (60 * if (compact) 1f else fontScale.coerceIn(1f, 2f)).dp,
                                )
                            }
                            if (compact) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${index + 1}ª", modifier = Modifier.width(26.dp), style = MaterialTheme.typography.labelLarge)
                                    Reps()
                                    Load()
                                }
                            } else {
                                Text("${index + 1}ª série", style = MaterialTheme.typography.labelLarge)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Reps", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Reps()
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Peso (kg)", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Load()
                                }
                            }
                            if (editing) {
                                TextButton(
                                    enabled = !isSaving,
                                    onClick = {
                                        onDraftChanged(draft.copy(individualSets = draft.individualSets.orEmpty()
                                            .filterIndexed { i, _ -> i != index }))
                                    }
                                ) { Text("Remover ${index + 1}ª série") }
                            }
                        }
                    }
                }
                if (editing) {
                    TextButton(
                        enabled = !isSaving,
                        onClick = {
                            val sets = draft.individualSets.orEmpty()
                            onDraftChanged(draft.copy(individualSets = sets + (sets.lastOrNull() ?: SetDraft("1", "0"))))
                        }
                    ) { Text("Adicionar série") }
                }
                if (!draft.hasValidSets()) {
                    Text("Informe repetições maiores que zero e peso para cada série (0 kg é permitido).")
                }
                if (editing) {
                    OutlinedTextField(
                        value = draft.restSeconds,
                        onValueChange = { onDraftChanged(draft.copy(restSeconds = it)) },
                        label = { Text("Descanso (s)") },
                        singleLine = true,
                        enabled = !isSaving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draft.notes,
                        onValueChange = { onDraftChanged(draft.copy(notes = it)) },
                        label = { Text("Observações") },
                        minLines = 2,
                        maxLines = 3,
                        enabled = !isSaving,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    if (draft.restSeconds.isNotBlank()) Text("Descanso: ${draft.restSeconds} s", style = MaterialTheme.typography.bodySmall)
                    if (draft.notes.isNotBlank()) Text("Observações: ${draft.notes}", style = MaterialTheme.typography.bodySmall)
                }
                if (hasLegacy) {
                    if (draft.individualSets != null) {
                        TextButton(onClick = { showLegacy = !showLegacy }) {
                            Text(if (showLegacy) "Ocultar referência anterior" else "Ver referência anterior")
                        }
                    }
                    if (draft.individualSets == null || showLegacy) {
                        Text(
                            "Referência anterior: ${draft.sets.ifBlank { "—" }} séries • " +
                                "${draft.reps.ifBlank { "—" }} reps • ${draft.loadKg.ifBlank { "—" }} kg",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !isSaving && draft.hasValidSets()) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Confirmar")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancelar") }
        }
    )
}

@Composable
private fun SetValueControl(
    label: String,
    value: String,
    index: Int,
    keyboardType: KeyboardType,
    enabled: Boolean,
    isError: Boolean,
    onValueChange: (String) -> Unit,
    adjust: (String, Int) -> String?,
    valueWidth: Dp,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val minus = adjust(value, -1)
        val plus = adjust(value, 1)
        IconButton(modifier = Modifier.size(40.dp), onClick = { minus?.let(onValueChange) }, enabled = enabled && minus != null) {
            Icon(Icons.Default.Remove, contentDescription = "Diminuir $label da ${index + 1}ª série", modifier = Modifier.size(18.dp))
        }
        val color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
        val shape = RoundedCornerShape(8.dp)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.width(valueWidth).heightIn(min = 40.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), shape)
                .border(1.dp, color, shape)
                .semantics { contentDescription = "$label da ${index + 1}ª série" },
            singleLine = true,
            enabled = enabled,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
                    inner()
                }
            },
        )
        IconButton(modifier = Modifier.size(40.dp), onClick = { plus?.let(onValueChange) }, enabled = enabled && plus != null) {
            Icon(Icons.Default.Add, contentDescription = "Aumentar $label da ${index + 1}ª série", modifier = Modifier.size(18.dp))
        }
    }
}
