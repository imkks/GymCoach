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
        BodyMetricEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class GymCoachDatabase : RoomDatabase() {
    abstract fun exerciseDao(): ExerciseDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun workoutExerciseDao(): WorkoutExerciseDao
    abstract fun setEntryDao(): SetEntryDao
    abstract fun formAnalysisDao(): FormAnalysisDao
    abstract fun bodyMetricDao(): BodyMetricDao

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

        @Volatile
        private var instance: GymCoachDatabase? = null

        fun get(context: Context): GymCoachDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GymCoachDatabase::class.java,
                    "gymcoach.db"
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }
    }
}
