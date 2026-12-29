package com.vfdeginformatica.mysuperapp.presentation.common

import com.vfdeginformatica.mysuperapp.domain.model.WorkoutItem
import com.vfdeginformatica.mysuperapp.domain.model.WorkoutSet
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_detail.contract.SetDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemDraftEditorTest {
    private val legacy = WorkoutItem("ex", 0, sets = 3, reps = "10-12", loadKg = 12.345, notes = "antigo")

    @Test
    fun `legacy data stays exact while editing notes or individual sets`() {
        val draft = legacy.toItemDraft()
        assertNull(draft.individualSets)
        val updated = legacy.applyDraft(draft.copy(
            notes = "nota", individualSets = listOf(SetDraft("10", "10"), SetDraft("8", "15,5"), SetDraft("6", "0"))
        ))
        assertEquals(legacy.sets, updated.sets)
        assertEquals(legacy.reps, updated.reps)
        assertEquals(legacy.loadKg, updated.loadKg)
        assertEquals(listOf(WorkoutSet(10, 10.0), WorkoutSet(8, 15.5), WorkoutSet(6, 0.0)), updated.individualSets)
        assertEquals("nota", updated.notes)
    }

    @Test
    fun `empty list remains explicit and legacy is not converted`() {
        val updated = legacy.applyDraft(legacy.toItemDraft().copy(individualSets = emptyList()))
        assertEquals(emptyList<WorkoutSet>(), updated.individualSets)
        assertEquals(legacy.reps, updated.reps)
    }

    @Test
    fun `every individual set requires positive reps and nonnegative load`() {
        val draft = legacy.toItemDraft()
        assertTrue(draft.hasValidSets())
        assertTrue(draft.copy(individualSets = emptyList()).hasValidSets())
        assertTrue(draft.copy(individualSets = listOf(SetDraft("10", "0"))).hasValidSets())
        for (invalid in listOf(SetDraft("", "10"), SetDraft("0", "10"), SetDraft("1", ""), SetDraft("1", "-1"), SetDraft("1", "1,234"), SetDraft("1000", "2"))) {
            assertFalse(draft.copy(individualSets = listOf(invalid)).hasValidSets())
        }
    }

    @Test
    fun `repetition buttons adjust one at a time and respect bounds`() {
        assertEquals("11", adjustReps("10", 1))
        assertEquals("9", adjustReps("10", -1))
        assertNull(adjustReps("1", -1))
        assertNull(adjustReps("999", 1))
        assertNull(adjustReps("", 1))
        assertNull(adjustReps("abc", -1))
    }

    @Test
    fun `weight buttons use exact one kilo steps while respecting decimal values and bounds`() {
        assertEquals("16,25", adjustLoad("15,25", 1))
        assertEquals("14,25", adjustLoad("15.25", -1))
        assertEquals("0", adjustLoad("0,5", -1))
        assertNull(adjustLoad("0", -1))
        assertEquals("999,99", adjustLoad("999,5", 1))
        assertNull(adjustLoad("999,99", 1))
        assertNull(adjustLoad("", 1))
        assertNull(adjustLoad("-1", 1))
    }
}
