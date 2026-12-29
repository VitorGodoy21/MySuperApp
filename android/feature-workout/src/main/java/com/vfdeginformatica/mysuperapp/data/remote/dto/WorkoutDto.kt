package com.vfdeginformatica.mysuperapp.data.remote.dto

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.PropertyName

data class WorkoutSetDto(
    var reps: Int = 0,
    var loadKg: Double = 0.0,
)

data class WorkoutItemDto(
    var exerciseId: String = "",
    var order: Int = 0,
    var sets: Int? = null,
    var reps: String? = null,
    var loadKg: Double? = null,
    var restSeconds: Int? = null,
    var notes: String = "",
    var individualSets: List<WorkoutSetDto>? = null,
)

data class WorkoutDto(
    @DocumentId
    var id: String = "",
    var userId: String = "",
    var name: String = "",
    /** Legacy single day; kept in sync with the first entry of [daysOfWeek] for older clients. */
    var dayOfWeek: String? = null,
    /** `MONDAY`…`SUNDAY` names; legacy documents without the field fall back to [dayOfWeek]. */
    var daysOfWeek: List<String>? = null,
    var items: List<WorkoutItemDto> = emptyList(),
    /** Denormalized from [items] so Firestore `array-contains` can find workouts using an exercise. */
    var exerciseIds: List<String> = emptyList(),
    var notes: String = "",
    /** [com.vfdeginformatica.mysuperapp.domain.model.WorkoutIcon] name; blank on legacy documents. */
    var icon: String = "",
    /**
     * Legacy documents without the field read as `false`. The `is` prefix makes Firestore's bean
     * mapper name the property `other`, so the Firestore field name is pinned explicitly.
     */
    @get:PropertyName("isOther")
    @set:PropertyName("isOther")
    var isOther: Boolean = false,
    var createdAt: Timestamp? = null,
    var updatedAt: Timestamp? = null,
)
