package com.evertrail.gymcoach.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ExerciseEntity::class,
        WorkoutEntity::class,
        WorkoutExerciseEntity::class,
        SetEntryEntity::class,
        FormAnalysisEntity::class,
        BodyMetricEntity::class
    ],
    version = 1,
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
        @Volatile
        private var instance: GymCoachDatabase? = null

        fun get(context: Context): GymCoachDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GymCoachDatabase::class.java,
                    "gymcoach.db"
                ).build().also { instance = it }
            }
    }
}
