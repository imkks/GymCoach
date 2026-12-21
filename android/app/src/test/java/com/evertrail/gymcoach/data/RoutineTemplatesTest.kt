package com.evertrail.gymcoach.data

import com.evertrail.gymcoach.data.catalog.ExerciseCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineTemplatesTest {

    private val now = 1_700_000_000_000L
    private val catalogIds: Set<String> =
        ExerciseCatalog.seedEntities(now).map { it.id }.toSet()

    @Test
    fun sixTemplatesWithFixedUniqueIdsAndNames() {
        assertEquals(6, RoutineTemplates.all.size)
        assertEquals(
            listOf(
                "template-push",
                "template-pull",
                "template-legs",
                "template-upper",
                "template-lower",
                "template-full-body"
            ),
            RoutineTemplates.all.map { it.id }
        )
        assertEquals(
            listOf("Push", "Pull", "Legs", "Upper", "Lower", "Full Body"),
            RoutineTemplates.all.map { it.name }
        )
        assertEquals(
            RoutineTemplates.all.size,
            RoutineTemplates.all.map { it.id }.toSet().size
        )
        assertEquals(
            (0 until 6).toList(),
            RoutineTemplates.all.map { it.orderIndex }
        )
    }

    @Test
    fun everyTemplateExerciseExistsInCatalog() {
        RoutineTemplates.all.forEach { template ->
            assertTrue("${template.id} has no items", template.items.isNotEmpty())
            template.items.forEach { item ->
                assertTrue(
                    "${template.id} references unknown exercise ${item.exerciseId}",
                    item.exerciseId in catalogIds
                )
            }
            // No exercise twice in one template (keeps fixed item ids unique).
            assertEquals(
                template.id,
                template.items.size,
                template.items.map { it.exerciseId }.toSet().size
            )
        }
    }

    @Test
    fun templateTargetsAreSane() {
        RoutineTemplates.all.forEach { template ->
            template.items.forEach { item ->
                assertTrue(item.targetSets in 1..6)
                assertTrue(item.restSec in 30..300)
                if (item.exerciseId == "plank") {
                    // Timed work: no rep target.
                    assertNull(item.targetRepsMin)
                    assertNull(item.targetRepsMax)
                } else {
                    assertNotNull("${item.exerciseId} reps min", item.targetRepsMin)
                    assertNotNull("${item.exerciseId} reps max", item.targetRepsMax)
                    assertTrue(item.targetRepsMin!! >= 1)
                    assertTrue(item.targetRepsMin <= item.targetRepsMax!!)
                }
            }
        }
    }

    @Test
    fun supersetGroupsHaveAtLeastTwoMembers() {
        RoutineTemplates.all.forEach { template ->
            template.items
                .mapNotNull { it.supersetGroupId }
                .groupingBy { it }
                .eachCount()
                .forEach { (groupId, count) ->
                    assertTrue("$groupId has $count member(s)", count >= 2)
                }
        }
    }

    @Test
    fun entitiesUseFixedIdsAndTemplateFlag() {
        val routines = RoutineTemplates.routineEntities(now)
        assertEquals(RoutineTemplates.all.map { it.id }, routines.map { it.id })
        routines.forEach { routine ->
            assertTrue(routine.isTemplate)
            assertNull(routine.deletedAt)
            assertEquals(now, routine.createdAt)
            assertEquals(now, routine.updatedAt)
        }

        val items = RoutineTemplates.routineExerciseEntities(now)
        assertEquals(
            RoutineTemplates.all.sumOf { it.items.size },
            items.size
        )
        // Deterministic, unique ids make re-seeding an upsert, not a duplicate.
        assertEquals(items.size, items.map { it.id }.toSet().size)
        assertEquals(items, RoutineTemplates.routineExerciseEntities(now))
        items.forEach { item ->
            assertTrue(item.id.startsWith(item.routineId + "-"))
            assertTrue(item.exerciseId in catalogIds)
            assertNull(item.deletedAt)
        }
        // Order indexes are 0-based and contiguous per routine.
        items.groupBy { it.routineId }.forEach { (_, routineItems) ->
            assertEquals(
                routineItems.indices.toList(),
                routineItems.map { it.orderIndex }
            )
        }
    }
}
