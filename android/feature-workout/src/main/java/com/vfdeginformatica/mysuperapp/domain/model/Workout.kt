package com.vfdeginformatica.mysuperapp.domain.model

data class WorkoutSet(val reps: Int, val loadKg: Double)

/**
 * One exercise inside a workout. Prescription fields (sets, reps, load, rest) are optional
 * so a workout can be assembled first and detailed later.
 */
data class WorkoutItem(
    val exerciseId: String,
    val order: Int,
    val sets: Int? = null,
    val reps: String? = null,
    val loadKg: Double? = null,
    val restSeconds: Int? = null,
    val notes: String = "",
    val individualSets: List<WorkoutSet>? = null,
)

data class Workout(
    val id: String = "",
    val name: String,
    /** Scheduled week days, sorted Monday→Sunday without duplicates; empty = unscheduled. */
    val daysOfWeek: List<WeekDay> = emptyList(),
    val items: List<WorkoutItem> = emptyList(),
    val notes: String = "",
    val icon: WorkoutIcon = WorkoutIcon.DEFAULT,
    /** Shown in the hub under the collapsible "Outros" group instead of the main list. */
    val isOther: Boolean = false,
) {
    val exerciseIds: List<String>
        get() = items.map { it.exerciseId }.distinct()

    /** "Seg, Qua, Sex" (or the full label when there is a single day); null when unscheduled. */
    val daysLabel: String?
        get() = when (daysOfWeek.size) {
            0 -> null
            1 -> daysOfWeek.single().label
            else -> daysOfWeek.joinToString(", ") { it.shortLabel }
        }

    fun occursOn(day: WeekDay): Boolean = day in daysOfWeek
}
