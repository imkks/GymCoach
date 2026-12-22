package com.evertrail.gymcoach.data.db

import com.evertrail.gymcoach.data.db.entity.BodyProfileEntity
import com.evertrail.gymcoach.data.db.entity.ExerciseEntity
import com.evertrail.gymcoach.data.db.entity.GymPlaceEntity
import com.evertrail.gymcoach.data.db.entity.ProgrammeEntity
import com.evertrail.gymcoach.data.db.entity.ReferenceTemplateEntity
import com.evertrail.gymcoach.data.db.entity.RoutineEntity
import com.evertrail.gymcoach.data.db.entity.RoutineFolderEntity
import com.evertrail.gymcoach.data.db.entity.RoutineSlotEntity
import com.evertrail.gymcoach.data.db.entity.RoutineWithSlots
import com.evertrail.gymcoach.data.db.entity.WorkoutExerciseEntity
import com.evertrail.gymcoach.data.db.entity.WorkoutSessionEntity
import com.evertrail.gymcoach.data.db.entity.WorkoutSessionWithExercises
import com.evertrail.gymcoach.data.db.entity.WorkoutSetEntity
import com.evertrail.gymcoach.domain.planning.ProgrammeWeek
import com.evertrail.gymcoach.domain.planning.TrainingProgramme
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.reference.ReferenceTemplate
import com.evertrail.gymcoach.tracker.EquipmentKind
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.LinkedFormMetrics
import com.evertrail.gymcoach.tracker.LogMode
import com.evertrail.gymcoach.tracker.MuscleGroup
import com.evertrail.gymcoach.tracker.PrKind
import com.evertrail.gymcoach.tracker.ProgressionPolicy
import com.evertrail.gymcoach.tracker.RoutineExerciseSlot
import com.evertrail.gymcoach.tracker.RoutineFolder
import com.evertrail.gymcoach.tracker.RoutineTemplate
import com.evertrail.gymcoach.tracker.SetScheme
import com.evertrail.gymcoach.tracker.SetType
import com.evertrail.gymcoach.tracker.WorkoutExercise
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.tracker.WorkoutSet
import org.json.JSONArray
import org.json.JSONObject

object EntityMappers {

    // --- GymPlace ---
    fun GymPlace.toEntity(): GymPlaceEntity = GymPlaceEntity(
        id = id,
        name = name,
        barWeightKg = barDefaults["barbell"] ?: barWeightKg,
        equipmentJson = JSONArray().apply { equipment.forEach { put(it.name) } }.toString(),
        platesJson = JSONObject().apply { plateInventory.forEach { (w, c) -> put(w.toString(), c) } }.toString(),
        dumbbellsJson = JSONArray().apply { ownedDumbbells.forEach { put(it) } }.toString(),
        isDefault = isDefault,
        barDefaultsJson = JSONObject().apply { barDefaults.forEach { (k, v) -> put(k, v) } }.toString(),
        stackWeightsJson = JSONObject().apply {
            stackWeights.forEach { (exId, vals) -> put(exId, JSONArray().apply { vals.forEach { put(it) } }) }
        }.toString()
    )

    fun GymPlaceEntity.toDomain(): GymPlace {
        val eqArr = runCatching { JSONArray(equipmentJson) }.getOrNull() ?: JSONArray()
        val eq = (0 until eqArr.length()).mapNotNull { EquipmentKind.fromName(eqArr.optString(it)) }
            .toSet().ifEmpty { EquipmentKind.entries.toSet() }
        val pObj = runCatching { JSONObject(platesJson) }.getOrNull() ?: JSONObject()
        val plates = linkedMapOf<Double, Int>()
        val keys = pObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val w = k.toDoubleOrNull() ?: continue
            val c = pObj.optInt(k, 0)
            if (w > 0 && c > 0) plates[w] = c
        }
        val dArr = runCatching { JSONArray(dumbbellsJson) }.getOrNull() ?: JSONArray()
        val dbs = (0 until dArr.length()).mapNotNull {
            dArr.optDouble(it).takeIf { d -> d.isFinite() && d > 0 }
        }.sorted()
        val barsObj = runCatching { JSONObject(barDefaultsJson) }.getOrNull()
        val bars = GymPlace.DEFAULT_BARS.toMutableMap().apply { put("barbell", barWeightKg) }
        if (barsObj != null) {
            val bKeys = barsObj.keys()
            while (bKeys.hasNext()) {
                val k = bKeys.next()
                val v = barsObj.optDouble(k)
                if (v.isFinite() && v >= 0.0) bars[k] = v
            }
        }
        val stacksObj = runCatching { JSONObject(stackWeightsJson) }.getOrNull()
        val stacks = linkedMapOf<String, List<Double>>()
        if (stacksObj != null) {
            val sKeys = stacksObj.keys()
            while (sKeys.hasNext()) {
                val k = sKeys.next()
                val arr = stacksObj.optJSONArray(k) ?: continue
                val vals = (0 until arr.length()).mapNotNull { arr.optDouble(it).takeIf { d -> d.isFinite() && d > 0 } }.sorted().distinct()
                if (vals.isNotEmpty()) stacks[k] = vals
            }
        }
        return GymPlace(
            id = id,
            name = name,
            barWeightKg = bars["barbell"] ?: barWeightKg,
            equipment = eq,
            plateInventory = plates.ifEmpty { GymPlace.COMMERCIAL_DEFAULT.plateInventory },
            ownedDumbbells = dbs.ifEmpty { GymPlace.COMMERCIAL_DEFAULT.ownedDumbbells },
            isDefault = isDefault,
            barDefaults = bars,
            stackWeights = stacks
        )
    }

    // --- ExerciseDef ---
    fun ExerciseDef.toEntity(
        isRemote: Boolean,
        stickyNote: String = "",
        isFavorite: Boolean = this.isFavorite,
        unitOverride: String? = this.unitOverride
    ): ExerciseEntity = ExerciseEntity(
        id = id,
        name = name,
        primaryMuscle = primaryMuscle.name,
        secondaryMusclesJson = JSONArray().apply { secondaryMuscles.forEach { put(it.name) } }.toString(),
        equipment = equipment.name,
        isCompound = isCompound,
        isBodyweight = isBodyweight,
        isUnilateral = isUnilateral,
        isPairedDumbbell = isPairedDumbbell,
        posePresetKey = posePresetKey,
        defaultIncrementKg = defaultIncrementKg,
        aliasesJson = JSONArray().apply { aliases.forEach { put(it) } }.toString(),
        isCustom = isCustom,
        isRemote = isRemote,
        instructionsJson = JSONArray().apply { instructions.forEach { put(it) } }.toString(),
        mediaPath = mediaPath,
        videoPath = videoPath,
        stickyNote = stickyNote,
        isFavorite = isFavorite,
        unitOverride = unitOverride,
        isAssisted = isAssisted,
        logMode = logMode.name,
        level = level
    )

    fun ExerciseEntity.toDomain(): ExerciseDef {
        val secArr = runCatching { JSONArray(secondaryMusclesJson) }.getOrNull() ?: JSONArray()
        val alArr = runCatching { JSONArray(aliasesJson) }.getOrNull() ?: JSONArray()
        val insArr = runCatching { JSONArray(instructionsJson) }.getOrNull() ?: JSONArray()
        return ExerciseDef(
            id = id,
            name = name,
            primaryMuscle = MuscleGroup.fromName(primaryMuscle) ?: MuscleGroup.CHEST,
            secondaryMuscles = (0 until secArr.length()).mapNotNull { MuscleGroup.fromName(secArr.optString(it)) },
            equipment = EquipmentKind.fromName(equipment) ?: EquipmentKind.BARBELL,
            isCompound = isCompound,
            isBodyweight = isBodyweight,
            isUnilateral = isUnilateral,
            isPairedDumbbell = isPairedDumbbell,
            posePresetKey = posePresetKey,
            defaultIncrementKg = defaultIncrementKg,
            aliases = (0 until alArr.length()).mapNotNull { alArr.optString(it).takeIf { s -> s.isNotBlank() } },
            isCustom = isCustom,
            instructions = (0 until insArr.length()).mapNotNull { insArr.optString(it).takeIf { s -> s.isNotBlank() } },
            mediaPath = mediaPath,
            videoPath = videoPath,
            isAssisted = isAssisted,
            logMode = LogMode.fromName(logMode),
            unitOverride = unitOverride,
            level = level.ifBlank { "Intermediate" },
            isFavorite = isFavorite
        )
    }

    // --- RoutineFolder ---
    fun RoutineFolder.toEntity(): RoutineFolderEntity = RoutineFolderEntity(
        id = id,
        name = name,
        orderIndex = orderIndex
    )

    fun RoutineFolderEntity.toDomain(): RoutineFolder = RoutineFolder(
        id = id,
        name = name,
        orderIndex = orderIndex
    )

    // --- TrainingProgramme ---
    fun TrainingProgramme.toEntity(): ProgrammeEntity = ProgrammeEntity(
        id = id,
        name = name,
        description = description,
        durationWeeks = durationWeeks,
        routineIdsJson = JSONArray().apply { routineIds.forEach { put(it) } }.toString(),
        weeksJson = JSONArray().apply { weeks.forEach { put(it.toJson()) } }.toString(),
        currentWeek = currentWeek,
        isPaused = isPaused,
        completedCycles = completedCycles,
        isActive = isActive,
        startedAtMs = startedAtMs
    )

    fun ProgrammeEntity.toDomain(): TrainingProgramme {
        val rArr = runCatching { JSONArray(routineIdsJson) }.getOrNull() ?: JSONArray()
        val wArr = runCatching { JSONArray(weeksJson) }.getOrNull() ?: JSONArray()
        val wks = (0 until wArr.length()).mapNotNull { wArr.optJSONObject(it)?.let(ProgrammeWeek::fromJson) }
        val dur = durationWeeks.coerceIn(1, 16)
        return TrainingProgramme(
            id = id,
            name = name,
            description = description,
            durationWeeks = dur,
            routineIds = (0 until rArr.length()).mapNotNull { rArr.optString(it).takeIf { s -> s.isNotBlank() } },
            weeks = wks,
            currentWeek = currentWeek.coerceIn(1, dur),
            isPaused = isPaused,
            completedCycles = completedCycles.coerceAtLeast(0),
            isActive = isActive,
            startedAtMs = startedAtMs
        )
    }

    // --- Routine ---
    fun RoutineTemplate.toEntities(orderIndex: Int = 0): Pair<RoutineEntity, List<RoutineSlotEntity>> {
        val entity = RoutineEntity(
            id = id,
            name = name,
            splitTag = splitTag,
            folderId = folderId,
            orderIndex = orderIndex
        )
        val slotEntities = slots.mapIndexed { idx, s ->
            RoutineSlotEntity(
                id = "${id}_slot_$idx",
                routineId = id,
                orderIndex = idx,
                exerciseId = s.exerciseId,
                targetSets = s.targetSets,
                targetRepMin = s.targetRepMin,
                targetRepMax = s.targetRepMax,
                targetRir = s.targetRir,
                restSeconds = s.restSeconds,
                progressionPolicy = s.progressionPolicy.name,
                supersetGroupId = s.supersetGroupId,
                backupExerciseIdsJson = JSONArray().apply { s.backupExerciseIds.forEach { put(it) } }.toString(),
                setScheme = s.setScheme.name,
                targetDurationSec = s.targetDurationSec,
                rpeCap = s.rpeCap,
                trainingMaxKg = s.trainingMaxKg
            )
        }
        return entity to slotEntities
    }

    fun RoutineWithSlots.toDomain(): RoutineTemplate = RoutineTemplate(
        id = routine.id,
        name = routine.name,
        splitTag = routine.splitTag,
        folderId = routine.folderId,
        slots = slots.sortedBy { it.orderIndex }.map { s ->
            val bArr = runCatching { JSONArray(s.backupExerciseIdsJson) }.getOrNull() ?: JSONArray()
            RoutineExerciseSlot(
                exerciseId = s.exerciseId,
                targetSets = s.targetSets,
                targetRepMin = s.targetRepMin,
                targetRepMax = s.targetRepMax,
                targetRir = s.targetRir,
                restSeconds = s.restSeconds,
                progressionPolicy = ProgressionPolicy.fromName(s.progressionPolicy),
                supersetGroupId = s.supersetGroupId,
                backupExerciseIds = (0 until bArr.length()).mapNotNull { bArr.optString(it).takeIf { str -> str.isNotBlank() } },
                setScheme = SetScheme.fromName(s.setScheme),
                targetDurationSec = s.targetDurationSec,
                rpeCap = s.rpeCap,
                trainingMaxKg = s.trainingMaxKg
            )
        }
    )

    // --- WorkoutSession ---
    fun WorkoutSession.toEntities(isActive: Boolean): Triple<WorkoutSessionEntity, List<WorkoutExerciseEntity>, List<WorkoutSetEntity>> {
        val sessEntity = WorkoutSessionEntity(
            id = id,
            routineId = routineId,
            gymPlaceId = gymPlaceId,
            name = name,
            startedAtMs = startedAtMs,
            finishedAtMs = finishedAtMs,
            bodyweightKg = bodyweightKg,
            isDeload = isDeload,
            noProg = noProg,
            sleepScore = sleepScore,
            energyScore = energyScore,
            notes = notes,
            isActive = isActive,
            pausedAtMs = pausedAtMs,
            pausedTotalMs = pausedTotalMs
        )
        val exEntities = ArrayList<WorkoutExerciseEntity>(exercises.size)
        val setEntities = ArrayList<WorkoutSetEntity>()
        exercises.forEachIndexed { eIdx, ex ->
            exEntities.add(
                WorkoutExerciseEntity(
                    id = ex.id,
                    sessionId = id,
                    exerciseId = ex.exerciseId,
                    orderIndex = eIdx,
                    supersetGroupId = ex.supersetGroupId,
                    swappedFromExerciseId = ex.swappedFromExerciseId,
                    routineSlotIndex = ex.routineSlotIndex,
                    isUnilateral = ex.isUnilateral,
                    isPairedDumbbell = ex.isPairedDumbbell,
                    targetSets = ex.targetSets,
                    targetRepMin = ex.targetRepMin,
                    targetRepMax = ex.targetRepMax,
                    targetRir = ex.targetRir,
                    restSeconds = ex.restSeconds,
                    progressionPolicy = ex.progressionPolicy.name,
                    notes = ex.notes,
                    backupExerciseIdsJson = JSONArray().apply { ex.backupExerciseIds.forEach { put(it) } }.toString(),
                    logMode = ex.logMode.name,
                    unitOverride = ex.unitOverride,
                    setScheme = ex.setScheme.name,
                    rpeCap = ex.rpeCap,
                    trainingMaxKg = ex.trainingMaxKg
                )
            )
            ex.sets.forEachIndexed { sIdx, set ->
                setEntities.add(
                    WorkoutSetEntity(
                        id = set.id,
                        workoutExerciseId = ex.id,
                        setIndex = sIdx,
                        setType = set.setType.name,
                        weightKg = set.weightKg,
                        reps = set.reps,
                        leftReps = set.leftReps,
                        rightReps = set.rightReps,
                        warmupPct = set.warmupPct,
                        isBareBar = set.isBareBar,
                        rir = set.rir,
                        rpe = set.rpe,
                        completed = set.completed,
                        completedAtMs = set.completedAtMs,
                        formAnalysisId = set.linkedForm?.recordId,
                        linkedFormJson = set.linkedForm?.toJson()?.toString(),
                        prBadgesJson = JSONArray().apply { set.prBadges.forEach { put(it.name) } }.toString(),
                        durationSec = set.durationSec,
                        distanceKm = set.distanceKm,
                        inclinePct = set.inclinePct,
                        note = set.note
                    )
                )
            }
        }
        return Triple(sessEntity, exEntities, setEntities)
    }

    fun WorkoutSessionWithExercises.toDomain(): WorkoutSession = WorkoutSession(
        id = session.id,
        routineId = session.routineId,
        gymPlaceId = session.gymPlaceId,
        name = session.name,
        startedAtMs = session.startedAtMs,
        finishedAtMs = session.finishedAtMs,
        bodyweightKg = session.bodyweightKg,
        isDeload = session.isDeload,
        noProg = session.noProg,
        sleepScore = session.sleepScore,
        energyScore = session.energyScore,
        notes = session.notes,
        pausedAtMs = session.pausedAtMs,
        pausedTotalMs = session.pausedTotalMs,
        exercises = exercises.sortedBy { it.exercise.orderIndex }.map { exRel ->
            val ex = exRel.exercise
            val bArr = runCatching { JSONArray(ex.backupExerciseIdsJson) }.getOrNull() ?: JSONArray()
            WorkoutExercise(
                id = ex.id,
                exerciseId = ex.exerciseId,
                orderIndex = ex.orderIndex,
                supersetGroupId = ex.supersetGroupId,
                swappedFromExerciseId = ex.swappedFromExerciseId,
                routineSlotIndex = ex.routineSlotIndex,
                isUnilateral = ex.isUnilateral,
                isPairedDumbbell = ex.isPairedDumbbell,
                targetSets = ex.targetSets,
                targetRepMin = ex.targetRepMin,
                targetRepMax = ex.targetRepMax,
                targetRir = ex.targetRir,
                restSeconds = ex.restSeconds,
                progressionPolicy = ProgressionPolicy.fromName(ex.progressionPolicy),
                notes = ex.notes,
                backupExerciseIds = (0 until bArr.length()).mapNotNull { bArr.optString(it).takeIf { str -> str.isNotBlank() } },
                logMode = LogMode.fromName(ex.logMode),
                unitOverride = ex.unitOverride,
                setScheme = SetScheme.fromName(ex.setScheme),
                rpeCap = ex.rpeCap,
                trainingMaxKg = ex.trainingMaxKg,
                sets = exRel.sets.sortedBy { it.setIndex }.map { s ->
                    val prArr = runCatching { JSONArray(s.prBadgesJson) }.getOrNull() ?: JSONArray()
                    WorkoutSet(
                        id = s.id,
                        setIndex = s.setIndex,
                        setType = SetType.fromName(s.setType),
                        weightKg = s.weightKg,
                        reps = s.reps,
                        leftReps = s.leftReps,
                        rightReps = s.rightReps,
                        warmupPct = s.warmupPct,
                        isBareBar = s.isBareBar,
                        rir = s.rir,
                        rpe = s.rpe,
                        completed = s.completed,
                        completedAtMs = s.completedAtMs,
                        linkedForm = s.linkedFormJson?.let { raw ->
                            runCatching { LinkedFormMetrics.fromJson(JSONObject(raw)) }.getOrNull()
                        },
                        prBadges = (0 until prArr.length()).mapNotNull { PrKind.fromName(prArr.optString(it)) },
                        durationSec = s.durationSec,
                        distanceKm = s.distanceKm,
                        inclinePct = s.inclinePct,
                        note = s.note
                    )
                }
            )
        }
    )

    // --- BodyProfile ---
    fun BodyProfile.toEntity(scannedAtMs: Long = System.currentTimeMillis()): BodyProfileEntity =
        BodyProfileEntity(
            id = "primary",
            heightCm = heightCm,
            neckCm = neckCm,
            torsoCm = torsoCm,
            upperArmCm = upperArmCm,
            forearmCm = forearmCm,
            thighCm = thighCm,
            shinCm = shinCm,
            shoulderWidthCm = shoulderWidthCm,
            scanMethod = scanMethod,
            scannedAtMs = scannedAtMs
        )

    fun BodyProfileEntity.toDomain(): BodyProfile = BodyProfile(
        heightCm = heightCm,
        neckCm = neckCm,
        torsoCm = torsoCm,
        upperArmCm = upperArmCm,
        forearmCm = forearmCm,
        thighCm = thighCm,
        shinCm = shinCm,
        shoulderWidthCm = shoulderWidthCm,
        scanMethod = scanMethod
    )

    // --- ReferenceTemplate ---
    fun ReferenceTemplate.toEntity(createdAtMs: Long = System.currentTimeMillis()): ReferenceTemplateEntity =
        ReferenceTemplateEntity(
            id = id,
            name = name,
            cameraView = cameraView,
            primaryJoint = primaryJoint,
            toleranceDeg = toleranceDeg,
            templateJson = toJson().toString(),
            createdAtMs = createdAtMs
        )

    fun ReferenceTemplateEntity.toDomain(): ReferenceTemplate? =
        runCatching { ReferenceTemplate.fromJson(JSONObject(templateJson)) }.getOrNull()
}
