package com.evertrail.gymcoach.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.evertrail.gymcoach.data.db.dao.BodyProfileDao
import com.evertrail.gymcoach.data.db.dao.BodyWeighInDao
import com.evertrail.gymcoach.data.db.dao.ExerciseDao
import com.evertrail.gymcoach.data.db.dao.FormAnalysisDao
import com.evertrail.gymcoach.data.db.dao.GymPlaceDao
import com.evertrail.gymcoach.data.db.dao.ProgrammeDao
import com.evertrail.gymcoach.data.db.dao.ReferenceTemplateDao
import com.evertrail.gymcoach.data.db.dao.RoutineDao
import com.evertrail.gymcoach.data.db.dao.RoutineFolderDao
import com.evertrail.gymcoach.data.db.dao.WorkoutDao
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
import com.evertrail.gymcoach.data.db.entity.WorkoutExerciseEntity
import com.evertrail.gymcoach.data.db.entity.WorkoutSessionEntity
import com.evertrail.gymcoach.data.db.entity.WorkoutSetEntity

@Database(
    entities = [
        GymPlaceEntity::class,
        ExerciseEntity::class,
        ExerciseAliasEntity::class,
        RoutineEntity::class,
        RoutineFolderEntity::class,
        RoutineSlotEntity::class,
        ProgrammeEntity::class,
        WorkoutSessionEntity::class,
        WorkoutExerciseEntity::class,
        WorkoutSetEntity::class,
        FormAnalysisEntity::class,
        BodyProfileEntity::class,
        ReferenceTemplateEntity::class,
        BodyWeighInEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class GymCoachDatabase : RoomDatabase() {
    abstract fun gymPlaceDao(): GymPlaceDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun routineDao(): RoutineDao
    abstract fun routineFolderDao(): RoutineFolderDao
    abstract fun programmeDao(): ProgrammeDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun formAnalysisDao(): FormAnalysisDao
    abstract fun bodyProfileDao(): BodyProfileDao
    abstract fun referenceTemplateDao(): ReferenceTemplateDao
    abstract fun bodyWeighInDao(): BodyWeighInDao

    companion object {
        const val DB_NAME = "gymcoach.db"

        @Volatile
        private var INSTANCE: GymCoachDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE gym_places ADD COLUMN barDefaultsJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE gym_places ADD COLUMN stackWeightsJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE exercises ADD COLUMN isAssisted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE exercises ADD COLUMN logMode TEXT NOT NULL DEFAULT 'REPS'")
                db.execSQL("ALTER TABLE routine_slots ADD COLUMN backupExerciseIdsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE routine_slots ADD COLUMN setScheme TEXT NOT NULL DEFAULT 'STRAIGHT'")
                db.execSQL("ALTER TABLE routine_slots ADD COLUMN targetDurationSec INTEGER")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN pausedAtMs INTEGER")
                db.execSQL("ALTER TABLE workout_sessions ADD COLUMN pausedTotalMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_exercises ADD COLUMN backupExerciseIdsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE workout_exercises ADD COLUMN logMode TEXT NOT NULL DEFAULT 'REPS'")
                db.execSQL("ALTER TABLE workout_exercises ADD COLUMN unitOverride TEXT")
                db.execSQL("ALTER TABLE workout_exercises ADD COLUMN setScheme TEXT NOT NULL DEFAULT 'STRAIGHT'")
                db.execSQL("ALTER TABLE workout_sets ADD COLUMN durationSec INTEGER")
                db.execSQL("ALTER TABLE workout_sets ADD COLUMN distanceKm REAL")
                db.execSQL("ALTER TABLE workout_sets ADD COLUMN inclinePct REAL")
                db.execSQL("ALTER TABLE workout_sets ADD COLUMN note TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS routine_folders (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "orderIndex INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS programmes (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "description TEXT NOT NULL, " +
                        "durationWeeks INTEGER NOT NULL, " +
                        "routineIdsJson TEXT NOT NULL, " +
                        "weeksJson TEXT NOT NULL, " +
                        "currentWeek INTEGER NOT NULL, " +
                        "isPaused INTEGER NOT NULL, " +
                        "completedCycles INTEGER NOT NULL, " +
                        "isActive INTEGER NOT NULL, " +
                        "startedAtMs INTEGER NOT NULL)"
                )
                db.execSQL("ALTER TABLE exercises ADD COLUMN level TEXT NOT NULL DEFAULT 'Intermediate'")
                db.execSQL("ALTER TABLE routine_slots ADD COLUMN rpeCap REAL")
                db.execSQL("ALTER TABLE routine_slots ADD COLUMN trainingMaxKg REAL")
                db.execSQL("ALTER TABLE workout_exercises ADD COLUMN rpeCap REAL")
                db.execSQL("ALTER TABLE workout_exercises ADD COLUMN trainingMaxKg REAL")
            }
        }

        fun getInstance(context: Context): GymCoachDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GymCoachDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
