package com.vfdeginformatica.mysuperapp.data.mapper

import com.vfdeginformatica.mysuperapp.data.remote.dto.WorkoutDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.WorkoutItemDto
import com.vfdeginformatica.mysuperapp.domain.model.WeekDay
import com.vfdeginformatica.mysuperapp.domain.model.Workout
import com.vfdeginformatica.mysuperapp.domain.model.WorkoutIcon
import com.vfdeginformatica.mysuperapp.domain.model.WorkoutItem
import com.vfdeginformatica.mysuperapp.domain.model.WorkoutSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutMapperTest {

    @Test
    fun `toDto derives distinct exerciseIds and re-indexes order from position`() {
        val workout = Workout(
            id = "w1",
            name = "Treino A",
            items = listOf(
                WorkoutItem("e2", order = 7),
                WorkoutItem("e1", order = 3),
                WorkoutItem("e2", order = 9),
            ),
        )

        val dto = workout.toDto()

        assertEquals(listOf("e2", "e1"), dto.exerciseIds)
        assertEquals(listOf(0, 1, 2), dto.items.map { it.order })
        assertEquals(listOf("e2", "e1", "e2"), dto.items.map { it.exerciseId })
    }

    @Test
    fun `toModel sorts items by order and re-indexes`() {
        val dto = WorkoutDto(
            id = "w1",
            name = "Treino A",
            dayOfWeek = "MONDAY",
            items = listOf(
                WorkoutItemDto(exerciseId = "e3", order = 5),
                WorkoutItemDto(exerciseId = "e1", order = 1),
                WorkoutItemDto(exerciseId = "e2", order = 3),
            ),
        )

        val model = dto.toModel()

        assertEquals(listOf(WeekDay.MONDAY), model.daysOfWeek)
        assertEquals(listOf("e1", "e2", "e3"), model.items.map { it.exerciseId })
        assertEquals(listOf(0, 1, 2), model.items.map { it.order })
    }

    @Test
    fun `daysOfWeek round trips sorted, mirrors the first day and wins over legacy dayOfWeek`() {
        val dto = Workout(id = "w1", name = "A", daysOfWeek = listOf(WeekDay.FRIDAY, WeekDay.MONDAY)).toDto()
        assertEquals(listOf("FRIDAY", "MONDAY"), dto.daysOfWeek)
        assertEquals("FRIDAY", dto.dayOfWeek)

        val model = WorkoutDto(
            id = "w1", name = "A", dayOfWeek = "SUNDAY",
            daysOfWeek = listOf("FRIDAY", "NOPE", "MONDAY", "FRIDAY"),
        ).toModel()
        assertEquals(listOf(WeekDay.MONDAY, WeekDay.FRIDAY), model.daysOfWeek)

        val unscheduled = WorkoutDto(id = "w2", name = "B", dayOfWeek = "SUNDAY", daysOfWeek = emptyList()).toModel()
        assertTrue(unscheduled.daysOfWeek.isEmpty())
        assertEquals(null, unscheduled.toDto().dayOfWeek)
    }

    @Test
    fun `round trip preserves prescription fields`() {
        val original = Workout(
            id = "w1",
            name = "Treino A",
            daysOfWeek = listOf(WeekDay.SATURDAY),
            notes = "leve",
            items = listOf(
                WorkoutItem("e1", 0, sets = 3, reps = "10-12", loadKg = 20.5, restSeconds = 60, notes = "n"),
                WorkoutItem("e2", 1),
            ),
        )

        val restored = original.toDto().toModel()

        assertEquals(original, restored)
    }

    @Test
    fun `individual sets round trip without losing old fields or explicit empty list`() {
        val items = listOf(
            WorkoutItem("old", 0, sets = 3, reps = "10-12", loadKg = 12.345, notes = "antigo"),
            WorkoutItem("new", 1, sets = 3, reps = "10-12", loadKg = 20.0,
                individualSets = listOf(WorkoutSet(10, 10.0), WorkoutSet(8, 15.0), WorkoutSet(6, 20.0))),
            WorkoutItem("empty", 2, sets = 4, individualSets = emptyList()),
        )
        val restored = Workout(name = "A", items = items).toDto().toModel()
        assertEquals(items, restored.items)
        assertEquals(null, restored.items[0].individualSets)
        assertEquals(emptyList<WorkoutSet>(), restored.items[2].individualSets)
    }

    @Test
    fun `icon round trips and legacy or unknown values fall back to dumbbell`() {
        val restored = Workout(id = "w1", name = "Cardio", icon = WorkoutIcon.TREADMILL).toDto().toModel()
        assertEquals(WorkoutIcon.TREADMILL, restored.icon)
        assertEquals(WorkoutIcon.DUMBBELL, WorkoutDto(id = "w2", name = "Velho").toModel().icon)
        assertEquals(WorkoutIcon.DUMBBELL, WorkoutDto(id = "w3", name = "X", icon = "NOPE").toModel().icon)
    }

    @Test
    fun `isOther round trips and legacy documents read as false`() {
        assertTrue(Workout(id = "w1", name = "Extra", isOther = true).toDto().toModel().isOther)
        assertFalse(Workout(id = "w2", name = "A").toDto().isOther)
        assertFalse(WorkoutDto(id = "w3", name = "Velho").toModel().isOther)
    }
}
