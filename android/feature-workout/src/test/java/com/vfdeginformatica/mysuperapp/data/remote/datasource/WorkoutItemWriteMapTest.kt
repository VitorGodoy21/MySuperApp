package com.vfdeginformatica.mysuperapp.data.remote.datasource

import com.vfdeginformatica.mysuperapp.data.remote.dto.WorkoutItemDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.WorkoutSetDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutItemWriteMapTest {
    @Test
    fun `write map preserves legacy, empty and ordered individual sets`() {
        val item = WorkoutItemDto(exerciseId = "e", sets = 3, reps = "10-12", loadKg = 10.0, notes = "antigo")
        val legacy = item.toWriteMap()
        assertNull(legacy["individualSets"])
        assertEquals(3, legacy["sets"])
        assertEquals("10-12", legacy["reps"])
        assertEquals("antigo", legacy["notes"])
        assertEquals(emptyList<Any>(), item.copy(individualSets = emptyList()).toWriteMap()["individualSets"])
        assertEquals(
            listOf(mapOf("reps" to 10, "loadKg" to 10.0), mapOf("reps" to 8, "loadKg" to 0.0)),
            item.copy(individualSets = listOf(WorkoutSetDto(10, 10.0), WorkoutSetDto(8, 0.0)))
                .toWriteMap()["individualSets"],
        )
    }
}
