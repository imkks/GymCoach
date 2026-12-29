package com.evertrail.gymcoach.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ExerciseEntity::class,
        WorkoutEntity::class,
        WorkoutExerciseEntity::class,
        SetEntryEntity::class,
        FormAnalysisEntity::class,
        BodyMetricEntity::class,
        RoutineEntity::class,
        RoutineExerciseEntity::class,
        ReadinessCheckInEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class GymCoachDatabase : RoomDatabase() {
    abstract fun exerciseDao(): ExerciseDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun workoutExerciseDao(): WorkoutExerciseDao
    abstract fun setEntryDao(): SetEntryDao
    abstract fun formAnalysisDao(): FormAnalysisDao
    abstract fun bodyMetricDao(): BodyMetricDao
    abstract fun routineDao(): RoutineDao
    abstract fun routineExerciseDao(): RoutineExerciseDao
    abstract fun readinessDao(): ReadinessDao

    companion object {
        /** v2: catalog fields on exercises (Batch 1). */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE exercises ADD COLUMN slug TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE exercises ADD COLUMN aliases TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE exercises ADD COLUMN cues TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE exercises ADD COLUMN commonMistakes TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE exercises ADD COLUMN alternatives TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE exercises ADD COLUMN defaultRestSec INTEGER NOT NULL DEFAULT 90")
                db.execSQL("ALTER TABLE exercises ADD COLUMN incrementKg REAL NOT NULL DEFAULT 2.5")
                db.execSQL("ALTER TABLE exercises ADD COLUMN catalogVersion INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_exercises_slug ON exercises (slug)")
            }
        }

        /** v3: routines + superset grouping (Batch 2 logging core). */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE workout_exercises ADD COLUMN supersetGroupId TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS routines (" +
                        "id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, " +
                        "notes TEXT NOT NULL, isTemplate INTEGER NOT NULL, " +
                        "orderIndex INTEGER NOT NULL, createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, deletedAt INTEGER)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS routine_exercises (" +
                        "id TEXT NOT NULL PRIMARY KEY, routineId TEXT NOT NULL, " +
                        "exerciseId TEXT NOT NULL, orderIndex INTEGER NOT NULL, " +
                        "targetSets INTEGER NOT NULL, targetRepsMin INTEGER, " +
                        "targetRepsMax INTEGER, restSec INTEGER, supersetGroupId TEXT, " +
                        "notes TEXT NOT NULL, createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, deletedAt INTEGER, " +
                        "FOREIGN KEY(routineId) REFERENCES routines(id) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE, " +
                        "FOREIGN KEY(exerciseId) REFERENCES exercises(id) " +
                        "ON UPDATE NO ACTION ON DELETE RESTRICT)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_routine_exercises_routineId " +
                        "ON routine_exercises (routineId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_routine_exercises_exerciseId " +
                        "ON routine_exercises (exerciseId)"
                )
            }
        }

        /** v4: daily readiness check-ins (Batch 7 adaptation). */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS readiness_checkins (" +
                        "id TEXT NOT NULL PRIMARY KEY, dateMillis INTEGER NOT NULL, " +
                        "sleep INTEGER NOT NULL, soreness INTEGER NOT NULL, " +
                        "energy INTEGER NOT NULL, notes TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, " +
                        "deletedAt INTEGER)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_readiness_checkins_dateMillis " +
                        "ON readiness_checkins (dateMillis)"
                )
            }
        }

        // The earlier tracker used the same file and version numbers with
        // different tables. Inspect the layout before running any ALTER.
        // Room wraps the entire upgrade and its schema validation in one transaction.
        internal val upgradesTo4 = (1..3).map { from ->
            object : Migration(from, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    val tracker = TrackerMigration.isTracker(db)
                    if (tracker) TrackerMigration.prepareFoundation(db)
                    if (tracker || from == 1) MIGRATION_1_2.migrate(db)
                    if (tracker || from <= 2) MIGRATION_2_3.migrate(db)
                    if (tracker) TrackerMigration.copyRecords(db, from)
                    MIGRATION_3_4.migrate(db)
                }
            }
        }.toTypedArray()

        @Volatile
        private var instance: GymCoachDatabase? = null

        fun get(context: Context): GymCoachDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GymCoachDatabase::class.java,
                    "gymcoach.db"
                ).addMigrations(*upgradesTo4).build().also { instance = it }
            }
    }
}
