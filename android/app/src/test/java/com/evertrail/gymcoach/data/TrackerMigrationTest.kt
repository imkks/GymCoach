package com.evertrail.gymcoach.data

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

class TrackerMigrationTest {
    /** Exercise the real migrations against SQLite. Only bridge the Android cursor and bind APIs. */
    private fun database(connection: Connection): SupportSQLiteDatabase =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java)) { _, method, args ->
            when (method.name) {
                "execSQL" -> connection.prepareStatement(args[0] as String).use { sql ->
                    (args.getOrNull(1) as? Array<*>)?.forEachIndexed { i, value -> sql.setObject(i + 1, value) }
                    sql.execute()
                }
                "query" -> {
                    val statement = connection.createStatement()
                    val result = statement.executeQuery(args[0] as String)
                    Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Cursor::class.java)) { _, call, values ->
                        when (call.name) {
                            "moveToNext" -> result.next()
                            "getColumnIndexOrThrow" -> result.findColumn(values[0] as String) - 1
                            "getString" -> result.getString((values[0] as Int) + 1)
                            "close" -> statement.close()
                            else -> error("Unexpected cursor method $call")
                        }
                    }
                }
                else -> error("Unexpected database method $method")
            }
        } as SupportSQLiteDatabase

    private fun Connection.scalar(sql: String): String? = createStatement().use { st ->
        st.executeQuery(sql).use { if (it.next()) it.getString(1) else null }
    }

    private fun Connection.seedTracker(version: Int) {
        val schema = checkNotNull(javaClass.getResourceAsStream("/tracker-v1.sql")).bufferedReader().use { it.readText() }
        createStatement().use { st ->
            st.execute("PRAGMA foreign_keys = ON")
            schema.split(';').filter { it.isNotBlank() }.forEach { st.execute(it) }
            st.execute("""INSERT INTO exercises VALUES ('bb_bench_press','Bench press','CHEST','["TRICEPS"]',
                'BARBELL',1,0,0,0,'bench',2.5,'["Bench"]',0,0,'["Press"]',NULL,NULL,'note',1,NULL)""")
            st.execute("INSERT INTO routines VALUES ('push','My push day','Push',NULL,'REGULAR',0)")
            st.execute("INSERT INTO routine_slots VALUES ('slot','push',0,'bb_bench_press',3,6,8,2,90,'ON','group')")
            st.execute("INSERT INTO routine_slots VALUES ('slot2','push',1,'removed',2,8,10,2,60,'ON','group')")
            st.execute("""INSERT INTO workout_sessions VALUES
                ('work','push','gym','Push',100,300,70,0,0,NULL,NULL,'notes',0,NULL),
                ('active',NULL,'gym','Work',400,NULL,70,0,0,NULL,NULL,'',1,NULL)""")
            st.execute("""INSERT INTO workout_exercises VALUES
                ('press','work','bb_bench_press',0,'group',NULL,0,0,0,3,6,8,2,90,'ON','notes')""")
            st.execute("""INSERT INTO workout_sets VALUES
                ('set','press',0,'WORKING',45.5,8,NULL,NULL,NULL,0,2,8,1,200,9,NULL,'[]'),
                ('open','press',1,'WARMUP',20,0,NULL,NULL,NULL,0,NULL,NULL,0,NULL,NULL,NULL,'[]')""")
            st.execute("""INSERT INTO form_analyses VALUES
                (9,'Live','bench','test','test','2D',80,8,NULL,NULL,'fix','{}',NULL,'{}',250)""")
            st.execute("INSERT INTO body_weighins VALUES ('bw',123,70,'local','note')")
            if (version >= 2) {
                st.execute("ALTER TABLE exercises ADD COLUMN logMode TEXT NOT NULL DEFAULT 'REPS'")
                st.execute("ALTER TABLE workout_sets ADD COLUMN durationSec INTEGER")
                st.execute("ALTER TABLE workout_sets ADD COLUMN distanceKm REAL")
                st.execute("ALTER TABLE workout_sets ADD COLUMN note TEXT NOT NULL DEFAULT ''")
                st.execute("UPDATE workout_sets SET durationSec=90, distanceKm=0.3, note='timed' WHERE id='set'")
            }
            if (version >= 3) st.execute("ALTER TABLE exercises ADD COLUMN level TEXT NOT NULL DEFAULT 'Intermediate'")
        }
    }

    @Test fun trackerLayoutUpgradesWithAllLinksAndSupersetGroupsIntact() {
        for (version in 1..3) DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            connection.seedTracker(version)
            connection.autoCommit = false
            val db = database(connection)
            GymCoachDatabase.upgradesTo4.single { it.startVersion == version }.migrate(db)
            connection.commit()
            assertFalse(TrackerMigration.isTracker(db))
            assertEquals(null, connection.scalar("PRAGMA foreign_key_check"))
            assertEquals("ok", connection.scalar("PRAGMA integrity_check"))
            assertEquals("2", connection.scalar("SELECT count(*) FROM routine_exercises WHERE supersetGroupId='group'"))
            assertEquals("My push day", connection.scalar("""SELECT r.name FROM routines r
                JOIN routine_exercises p ON r.id=p.routineId JOIN exercises e ON p.exerciseId=e.id
                JOIN workout_exercises we ON e.id=we.exerciseId JOIN workouts w ON w.id=we.workoutId
                WHERE w.routineId=r.id AND e.id='barbell-bench-press' AND e.isFavorite=1
                    AND p.targetRepsMin=6 AND p.restSec=90 AND we.supersetGroupId='group'"""))
            assertEquals("active", connection.scalar("SELECT id FROM workouts WHERE endedAt IS NULL"))
            assertEquals("2", connection.scalar("SELECT count(*) FROM set_entries"))
            assertEquals("warmup", connection.scalar("SELECT setType FROM set_entries WHERE completedAt IS NULL"))
            assertEquals("45.5", connection.scalar("""SELECT s.weightKg FROM set_entries s
                JOIN form_analyses a ON a.setEntryId=s.id WHERE a.score=80 AND s.completedAt=200"""))
            assertEquals("70.0", connection.scalar("SELECT value FROM body_metrics WHERE type='weight'"))
            assertEquals("note", connection.scalar("SELECT stickyNote FROM tracker_exercises"))
            assertEquals("0", connection.scalar("SELECT count(*) FROM readiness_checkins"))
            if (version >= 2) assertEquals("300.0", connection.scalar("SELECT distanceM FROM set_entries WHERE notes='timed'"))
        }
    }

    @Test fun foundationUpgradesStillRunOnceAndPreserveExistingRecords() {
        for (version in 1..3) DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            val db = database(connection)
            db.execSQL("CREATE TABLE exercises (id TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE workout_exercises (id TEXT PRIMARY KEY, workoutId TEXT)")
            db.execSQL("INSERT INTO workout_exercises VALUES ('old', 'work')")
            if (version >= 2) GymCoachDatabase.MIGRATION_1_2.migrate(db)
            if (version >= 3) {
                GymCoachDatabase.MIGRATION_2_3.migrate(db)
                db.execSQL("UPDATE workout_exercises SET supersetGroupId = 'original'")
            }
            GymCoachDatabase.upgradesTo4.single { it.startVersion == version }.migrate(db)
            assertEquals(if (version == 3) "original" else null,
                connection.scalar("SELECT supersetGroupId FROM workout_exercises WHERE id='old'"))
            assertEquals("work", connection.scalar("SELECT workoutId FROM workout_exercises"))
            assertEquals("0", connection.scalar("SELECT count(*) FROM readiness_checkins"))
        }
    }
}
