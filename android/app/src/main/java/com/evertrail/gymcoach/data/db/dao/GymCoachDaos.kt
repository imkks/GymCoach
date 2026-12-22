package com.evertrail.gymcoach.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.evertrail.gymcoach.data.db.entity.BodyProfileEntity
import com.evertrail.gymcoach.data.db.entity.BodyWeighInEntity
import com.evertrail.gymcoach.data.db.entity.ExerciseAliasEntity
import com.evertrail.gymcoach.data.db.entity.ExerciseEntity
import com.evertrail.gymcoach.data.db.entity.FormAnalysisEntity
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
import kotlinx.coroutines.flow.Flow

@Dao
interface GymPlaceDao {
    @Query("SELECT * FROM gym_places ORDER BY isDefault DESC, name ASC")
    fun observeAll(): Flow<List<GymPlaceEntity>>

    @Query("SELECT COUNT(*) FROM gym_places")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(place: GymPlaceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(places: List<GymPlaceEntity>)

    @Query("DELETE FROM gym_places WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercises WHERE isCustom = 1 ORDER BY name ASC")
    fun observeCustomExercises(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE isRemote = 1 ORDER BY name ASC")
    fun observeRemoteCatalog(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE stickyNote != ''")
    fun observeStickyNotes(): Flow<List<ExerciseEntity>>

    @Query("SELECT id FROM exercises WHERE isFavorite = 1")
    fun observeFavoriteIds(): Flow<List<String>>

    @Query("UPDATE exercises SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: String, isFavorite: Boolean)

    @Query("DELETE FROM exercises WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustomById(id: String)

    @Query("UPDATE workout_exercises SET exerciseId = :toId WHERE exerciseId = :fromId")
    suspend fun reassignWorkoutExercises(fromId: String, toId: String)

    @Query("UPDATE routine_slots SET exerciseId = :toId WHERE exerciseId = :fromId")
    suspend fun reassignRoutineSlots(fromId: String, toId: String)

    @Transaction
    suspend fun mergeExercise(fromId: String, toId: String, alias: ExerciseAliasEntity) {
        reassignWorkoutExercises(fromId, toId)
        reassignRoutineSlots(fromId, toId)
        upsertAliases(listOf(alias))
        deleteCustomById(fromId)
    }

    @Query("SELECT stickyNote FROM exercises WHERE id = :id LIMIT 1")
    suspend fun getStickyNote(id: String): String?

    @Query("SELECT * FROM exercises WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ExerciseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(exercise: ExerciseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(exercises: List<ExerciseEntity>)

    @Query("UPDATE exercises SET stickyNote = :note WHERE id = :id")
    suspend fun updateStickyNote(id: String, note: String)

    @Query("DELETE FROM exercises WHERE isRemote = 1 AND isCustom = 0")
    suspend fun clearRemoteCatalog()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAliases(aliases: List<ExerciseAliasEntity>)

    @Transaction
    suspend fun replaceRemoteCatalog(exercises: List<ExerciseEntity>) {
        // Keep sticky notes for any exercise IDs that already exist locally.
        clearRemoteCatalog()
        if (exercises.isNotEmpty()) upsertAll(exercises)
    }
}

@Dao
interface RoutineDao {
    @Transaction
    @Query("SELECT * FROM routines ORDER BY orderIndex ASC, name ASC")
    fun observeAllWithSlots(): Flow<List<RoutineWithSlots>>

    @Query("SELECT COUNT(*) FROM routines")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutine(routine: RoutineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSlots(slots: List<RoutineSlotEntity>)

    @Query("DELETE FROM routine_slots WHERE routineId = :routineId")
    suspend fun deleteSlotsForRoutine(routineId: String)

    @Query("DELETE FROM routines WHERE id = :routineId")
    suspend fun deleteById(routineId: String)

    @Query("UPDATE routines SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolderReferences(folderId: String)

    @Query("UPDATE routines SET orderIndex = :orderIndex WHERE id = :id")
    suspend fun updateOrder(id: String, orderIndex: Int)

    @Transaction
    suspend fun reorder(orderedIds: List<String>) {
        orderedIds.forEachIndexed { idx, id -> updateOrder(id, idx) }
    }

    @Transaction
    suspend fun saveRoutineWithSlots(routine: RoutineEntity, slots: List<RoutineSlotEntity>) {
        upsertRoutine(routine)
        deleteSlotsForRoutine(routine.id)
        if (slots.isNotEmpty()) upsertSlots(slots)
    }
}

@Dao
interface RoutineFolderDao {
    @Query("SELECT * FROM routine_folders ORDER BY orderIndex ASC, name ASC")
    fun observeAll(): Flow<List<RoutineFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: RoutineFolderEntity)

    @Query("DELETE FROM routine_folders WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ProgrammeDao {
    @Query("SELECT * FROM programmes ORDER BY isActive DESC, name ASC")
    fun observeAll(): Flow<List<ProgrammeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(programme: ProgrammeEntity)

    @Query("DELETE FROM programmes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE programmes SET isActive = 0")
    suspend fun clearActive()

    @Query("UPDATE programmes SET isActive = 1, isPaused = 0 WHERE id = :id")
    suspend fun activate(id: String)

    @Transaction
    suspend fun setActive(id: String) {
        clearActive()
        activate(id)
    }
}

@Dao
interface WorkoutDao {
    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE isActive = 0 ORDER BY startedAtMs DESC")
    fun observeHistoryWithExercises(): Flow<List<WorkoutSessionWithExercises>>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE isActive = 0 ORDER BY startedAtMs ASC")
    suspend fun getAllHistoryWithExercisesOnce(): List<WorkoutSessionWithExercises>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE isActive = 1 ORDER BY startedAtMs DESC LIMIT 1")
    fun observeActiveSession(): Flow<WorkoutSessionWithExercises?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: WorkoutSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExercises(exercises: List<WorkoutExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSets(sets: List<WorkoutSetEntity>)

    @Query("DELETE FROM workout_exercises WHERE sessionId = :sessionId")
    suspend fun deleteExercisesForSession(sessionId: String)

    @Query("DELETE FROM workout_sessions WHERE isActive = 1")
    suspend fun clearActiveSessions()

    @Query("DELETE FROM workout_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: String)

    @Transaction
    suspend fun saveSessionGraph(
        session: WorkoutSessionEntity,
        exercises: List<WorkoutExerciseEntity>,
        sets: List<WorkoutSetEntity>
    ) {
        if (session.isActive) clearActiveSessions()
        upsertSession(session)
        deleteExercisesForSession(session.id)
        if (exercises.isNotEmpty()) upsertExercises(exercises)
        if (sets.isNotEmpty()) upsertSets(sets)
    }

    @Transaction
    suspend fun insertHistorySessions(
        graphs: List<Triple<WorkoutSessionEntity, List<WorkoutExerciseEntity>, List<WorkoutSetEntity>>>
    ) {
        for ((session, exercises, sets) in graphs) {
            upsertSession(session)
            deleteExercisesForSession(session.id)
            if (exercises.isNotEmpty()) upsertExercises(exercises)
            if (sets.isNotEmpty()) upsertSets(sets)
        }
    }
}

@Dao
interface FormAnalysisDao {
    @Query("SELECT * FROM form_analyses ORDER BY createdAtMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<FormAnalysisEntity>>

    @Query("SELECT * FROM form_analyses WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): FormAnalysisEntity?

    @Query("SELECT MAX(id) FROM form_analyses")
    suspend fun maxId(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FormAnalysisEntity)

    @Query("UPDATE form_analyses SET coachResponseJson = :coachJson WHERE id = :id")
    suspend fun updateCoachResponse(id: Long, coachJson: String)

    @Query("DELETE FROM form_analyses WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BodyProfileDao {
    @Query("SELECT * FROM body_profiles WHERE id = 'primary' LIMIT 1")
    fun observePrimary(): Flow<BodyProfileEntity?>

    @Query("SELECT * FROM body_profiles WHERE id = 'primary' LIMIT 1")
    suspend fun getPrimary(): BodyProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: BodyProfileEntity)

    @Query("DELETE FROM body_profiles WHERE id = 'primary'")
    suspend fun clear()
}

@Dao
interface ReferenceTemplateDao {
    @Query("SELECT * FROM reference_templates ORDER BY name ASC")
    fun observeAll(): Flow<List<ReferenceTemplateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(template: ReferenceTemplateEntity)

    @Query("DELETE FROM reference_templates WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BodyWeighInDao {
    @Query("SELECT * FROM body_weighins ORDER BY recordedAtMs DESC")
    fun observeAll(): Flow<List<BodyWeighInEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: BodyWeighInEntity)
}
