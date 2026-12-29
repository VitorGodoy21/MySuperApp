package com.vfdeginformatica.mysuperapp.presentation.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.vfdeginformatica.mysuperapp.domain.model.WorkoutItem
import com.vfdeginformatica.mysuperapp.domain.model.WorkoutSet
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_detail.contract.ItemDraft
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_detail.contract.SetDraft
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
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(exerciseName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (draft.sets.isNotBlank() || draft.reps.isNotBlank() || draft.loadKg.isNotBlank()) {
                    Text(
                        "Referência anterior: ${draft.sets.ifBlank { "—" }} séries • " +
                            "${draft.reps.ifBlank { "—" }} reps • ${draft.loadKg.ifBlank { "—" }} kg"
                    )
                }
                draft.individualSets.orEmpty().forEachIndexed { index, set ->
                    Text("${index + 1}ª série")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = set.reps,
                            onValueChange = { value ->
                                onDraftChanged(draft.copy(individualSets = draft.individualSets.orEmpty()
                                    .mapIndexed { i, current -> if (i == index) current.copy(reps = value) else current }))
                            },
                            label = { Text("Reps") },
                            isError = set.reps.isNotBlank() && !set.validReps(),
                            singleLine = true, enabled = !isSaving,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = set.loadKg,
                            onValueChange = { value ->
                                onDraftChanged(draft.copy(individualSets = draft.individualSets.orEmpty()
                                    .mapIndexed { i, current -> if (i == index) current.copy(loadKg = value) else current }))
                            },
                            label = { Text("Peso (kg)") },
                            isError = set.loadKg.isNotBlank() && !set.validLoad(),
                            singleLine = true, enabled = !isSaving,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    TextButton(
                        enabled = !isSaving,
                        onClick = {
                            onDraftChanged(draft.copy(individualSets = draft.individualSets.orEmpty()
                                .filterIndexed { i, _ -> i != index }))
                        }
                    ) { Text("Remover ${index + 1}ª série") }
                }
                TextButton(
                    enabled = !isSaving,
                    onClick = { onDraftChanged(draft.copy(individualSets = draft.individualSets.orEmpty() + SetDraft())) }
                ) { Text("Adicionar série") }
                if (!draft.hasValidSets()) {
                    Text("Informe repetições maiores que zero e peso para cada série (0 kg é permitido).")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.restSeconds,
                        onValueChange = { onDraftChanged(draft.copy(restSeconds = it)) },
                        label = { Text("Descanso (s)") },
                        singleLine = true,
                        enabled = !isSaving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = draft.notes,
                    onValueChange = { onDraftChanged(draft.copy(notes = it)) },
                    label = { Text("Observações") },
                    minLines = 2,
                    maxLines = 3,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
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
