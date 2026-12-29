package com.vfdeginformatica.mysuperapp.presentation.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_detail.contract.ItemDraft
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_detail.contract.SetDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class ItemDraftDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun quickAdjustmentsAndDecimalEntryDoNotRequireEditingMode() {
        val draft = mutableStateOf(ItemDraft(individualSets = listOf(SetDraft("10", "15,5"))))
        var confirmed = false
        compose.setContent {
            MaterialTheme {
                ItemDraftDialog("Exercício", draft.value, { draft.value = it }, { confirmed = true }, {})
            }
        }
        compose.onNodeWithText("Adicionar série").assertDoesNotExist()
        compose.onNodeWithText("Remover 1ª série").assertDoesNotExist()
        compose.onNodeWithContentDescription("Aumentar Repetições da 1ª série").performClick()
        compose.onNodeWithContentDescription("Diminuir Peso (kg) da 1ª série").performClick()
        compose.onNodeWithContentDescription("Peso (kg) da 1ª série").performTextReplacement("12,75")
        compose.runOnIdle {
            assertEquals(SetDraft("11", "12,75"), draft.value.individualSets?.single())
            assertEquals(false, confirmed)
        }
        compose.onNodeWithText("Confirmar").performClick()
        compose.runOnIdle { assertEquals(true, confirmed) }
    }

    @Test
    fun editingModeGatesAddingAndRemovingWithoutConvertingLegacyOnOpen() {
        val draft = mutableStateOf(ItemDraft(sets = "3", reps = "10", loadKg = "15"))
        compose.setContent {
            MaterialTheme {
                ItemDraftDialog("Exercício", draft.value, { draft.value = it }, {}, {})
            }
        }
        compose.onNodeWithText("Nenhuma série individual configurada.").assertIsDisplayed()
        compose.runOnIdle { assertNull(draft.value.individualSets) }
        compose.onNodeWithText("Editar exercício").performClick()
        compose.onNodeWithText("Adicionar série").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(SetDraft("1", "0")), draft.value.individualSets) }
        compose.onNodeWithText("Remover 1ª série").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(emptyList<SetDraft>(), draft.value.individualSets) }
        compose.onNodeWithText("Concluir edição").performScrollTo().performClick()
        compose.onNodeWithText("Adicionar série").assertDoesNotExist()
    }
}
