package com.evertrail.gymcoach.data

/**
 * Seeded starter routines (Batch 2): Push / Pull / Legs / Upper / Lower /
 * Full Body.
 *
 * Template and template-exercise ids are fixed strings ("template-push",
 * "template-push-barbell-bench-press", ...) so seeding is idempotent:
 * [RoutineRepository.ensureTemplatesSeeded] only inserts when no template
 * rows exist, and re-inserting would upsert the same rows rather than
 * duplicate them. Exercise ids are catalog slugs (catalog rows use their
 * slug as id — see data/catalog/ExerciseCatalog.kt); every slug below is
 * verified against the catalog in RoutineTemplatesTest.
 */
object RoutineTemplates {

    data class TemplateItem(
        val exerciseId: String,
        val targetSets: Int,
        /** Null only for timed work (plank), where reps do not apply. */
        val targetRepsMin: Int?,
        val targetRepsMax: Int?,
        val restSec: Int,
        val supersetGroupId: String? = null
    )

    data class Template(
        val id: String,
        val name: String,
        val notes: String,
        val orderIndex: Int,
        val items: List<TemplateItem>
    ) {
        fun toRoutineEntity(now: Long): RoutineEntity = RoutineEntity(
            id = id,
            name = name,
            notes = notes,
            isTemplate = true,
            orderIndex = orderIndex,
            createdAt = now,
            updatedAt = now,
            deletedAt = null
        )

        fun toRoutineExerciseEntities(now: Long): List<RoutineExerciseEntity> =
            items.mapIndexed { index, item ->
                RoutineExerciseEntity(
                    id = "$id-${item.exerciseId}",
                    routineId = id,
                    exerciseId = item.exerciseId,
                    orderIndex = index,
                    targetSets = item.targetSets,
                    targetRepsMin = item.targetRepsMin,
                    targetRepsMax = item.targetRepsMax,
                    restSec = item.restSec,
                    supersetGroupId = item.supersetGroupId,
                    notes = "",
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null
                )
            }
    }

    val all: List<Template> = listOf(
        Template(
            id = "template-push",
            name = "Push",
            notes = "Chest, shoulders and triceps.",
            orderIndex = 0,
            items = listOf(
                TemplateItem("barbell-bench-press", 4, 5, 8, 180),
                TemplateItem("incline-dumbbell-press", 3, 8, 12, 120),
                TemplateItem("overhead-press", 3, 6, 10, 150),
                TemplateItem("lateral-raise", 3, 12, 20, 60),
                TemplateItem("triceps-pushdown", 3, 10, 15, 90)
            )
        ),
        Template(
            id = "template-pull",
            name = "Pull",
            notes = "Back, rear delts and biceps.",
            orderIndex = 1,
            items = listOf(
                TemplateItem("pull-up", 4, 5, 10, 180),
                TemplateItem("barbell-bent-over-row", 4, 6, 10, 150),
                TemplateItem("lat-pulldown", 3, 10, 15, 120),
                TemplateItem("face-pull", 3, 15, 20, 60),
                TemplateItem("barbell-curl", 3, 8, 12, 90)
            )
        ),
        Template(
            id = "template-legs",
            name = "Legs",
            notes = "Quads, hamstrings, glutes and calves.",
            orderIndex = 2,
            items = listOf(
                TemplateItem("barbell-back-squat", 4, 5, 8, 180),
                TemplateItem("romanian-deadlift", 3, 8, 12, 150),
                TemplateItem("leg-press", 3, 10, 15, 120),
                TemplateItem("lying-leg-curl", 3, 10, 15, 90),
                TemplateItem("standing-calf-raise", 4, 10, 15, 60)
            )
        ),
        Template(
            id = "template-upper",
            name = "Upper",
            notes = "Upper body; arms supersetted to finish.",
            orderIndex = 3,
            items = listOf(
                TemplateItem("barbell-bench-press", 4, 5, 8, 180),
                TemplateItem("barbell-bent-over-row", 4, 6, 10, 150),
                TemplateItem("overhead-press", 3, 6, 10, 150),
                TemplateItem("lat-pulldown", 3, 10, 15, 120),
                TemplateItem("lateral-raise", 3, 12, 20, 60),
                TemplateItem(
                    "hammer-curl", 3, 10, 15, 60,
                    supersetGroupId = "template-upper-arms"
                ),
                TemplateItem(
                    "triceps-pushdown", 3, 10, 15, 60,
                    supersetGroupId = "template-upper-arms"
                )
            )
        ),
        Template(
            id = "template-lower",
            name = "Lower",
            notes = "Lower body with a hip-thrust finisher.",
            orderIndex = 4,
            items = listOf(
                TemplateItem("barbell-back-squat", 4, 5, 8, 180),
                TemplateItem("romanian-deadlift", 3, 8, 12, 150),
                TemplateItem("leg-extension", 3, 12, 15, 90),
                TemplateItem("lying-leg-curl", 3, 10, 15, 90),
                TemplateItem("hip-thrust", 3, 8, 12, 120),
                TemplateItem("standing-calf-raise", 4, 10, 15, 60)
            )
        ),
        Template(
            id = "template-full-body",
            name = "Full Body",
            notes = "One session, everything trained.",
            orderIndex = 5,
            items = listOf(
                TemplateItem("barbell-back-squat", 3, 5, 8, 180),
                TemplateItem("barbell-bench-press", 3, 6, 10, 150),
                TemplateItem("seated-cable-row", 3, 8, 12, 120),
                TemplateItem("romanian-deadlift", 3, 8, 12, 150),
                TemplateItem("lat-pulldown", 3, 10, 15, 120),
                // Timed core work: no rep target.
                TemplateItem("plank", 3, null, null, 60)
            )
        )
    )

    fun routineEntities(now: Long): List<RoutineEntity> =
        all.map { it.toRoutineEntity(now) }

    fun routineExerciseEntities(now: Long): List<RoutineExerciseEntity> =
        all.flatMap { it.toRoutineExerciseEntities(now) }
}
