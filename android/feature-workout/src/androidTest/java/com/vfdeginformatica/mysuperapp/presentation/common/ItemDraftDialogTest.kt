package com.vfdeginformatica.mysuperapp.presentation.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
        compose.onNodeWithText("Editar").performClick()
        compose.onNodeWithText("Adicionar série").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(SetDraft("1", "0")), draft.value.individualSets) }
        compose.onNodeWithText("Remover 1ª série").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(emptyList<SetDraft>(), draft.value.individualSets) }
        compose.onNodeWithText("Concluir").performClick()
        compose.onNodeWithText("Adicionar série").assertDoesNotExist()
    }

    @Test
    fun setsAreCompactAndLegacyReferenceIsAvailableOnDemand() {
        val draft = mutableStateOf(ItemDraft(
            sets = "3", reps = "10", loadKg = "15",
            individualSets = listOf(
                SetDraft("10", "15"), SetDraft("8", "17,5"),
                SetDraft("6", "20"), SetDraft("6", "22,5"),
            ),
        ))
        compose.setContent {
            MaterialTheme { ItemDraftDialog("Exercício", draft.value, { draft.value = it }, {}, {}) }
        }
        val first = compose.onNodeWithContentDescription("Repetições da 1ª série").assertIsDisplayed()
        val fourth = compose.onNodeWithContentDescription("Peso (kg) da 4ª série")
        if (compose.onAllNodesWithText("Nº").fetchSemanticsNodes().isNotEmpty()) {
            val firstBounds: Rect = first.fetchSemanticsNode().boundsInRoot
            val fourthBounds: Rect = fourth.fetchSemanticsNode().boundsInRoot
            assertEquals(true, fourthBounds.bottom - firstBounds.top <= 200f * compose.density.density)
        }
        fourth.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ver referência anterior").performScrollTo().performClick()
        compose.onNodeWithText("Referência anterior: 3 séries • 10 reps • 15 kg").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun decimalEntrySupportsLargeValues() {
        val draft = mutableStateOf(ItemDraft(individualSets = listOf(SetDraft("10", "15,5"))))
        compose.setContent {
            MaterialTheme {
                ItemDraftDialog("Exercício", draft.value, { draft.value = it }, {}, {})
            }
        }
        compose.onNodeWithContentDescription("Peso (kg) da 1ª série")
            .performTextReplacement("999,99")
        compose.runOnIdle { assertEquals("999,99", draft.value.individualSets?.single()?.loadKg) }
        compose.onNodeWithContentDescription("Diminuir Peso (kg) da 1ª série").performClick()
        compose.runOnIdle { assertEquals("998,99", draft.value.individualSets?.single()?.loadKg) }
    }
}
