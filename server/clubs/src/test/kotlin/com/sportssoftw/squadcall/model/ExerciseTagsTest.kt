package com.sportssoftw.squadcall.model

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The tags each sport offers, and the rules the server checks on an exercise's tags.
class ExerciseTagsTest {

    private fun tagsOf(sport: SportType) = exerciseTagsFor(sport).values.flatten()

    @Test
    fun eachSportShowsOnlyItsOwnTags() {
        val football = tagsOf(SportType.FOOTBALL)
        val futsal = tagsOf(SportType.FUTSAL)
        assertTrue(ExerciseTag.FLYING_GOALKEEPER in futsal)
        assertFalse(ExerciseTag.FLYING_GOALKEEPER in football)
        for (tag in listOf(ExerciseTag.CROSSING, ExerciseTag.HEADING)) {
            assertTrue(tag in football)
            assertFalse(tag in futsal)
        }
    }

    @Test
    fun bothSportsHaveEveryGroup() {
        for (sport in listOf(SportType.FOOTBALL, SportType.FUTSAL)) {
            assertEquals(ExerciseTagGroup.entries, exerciseTagsFor(sport).keys.toList())
        }
    }

    @Test
    fun countsPerSport() {
        assertEquals(44, tagsOf(SportType.FOOTBALL).size)
        assertEquals(43, tagsOf(SportType.FUTSAL).size)
    }

    @Test
    fun noTagsIsFine() {
        assertNull(exerciseTagsProblem(emptyList()))
    }

    @Test
    fun refusesAnUnknownOrRepeatedCode() {
        assertNotNull(exerciseTagsProblem(listOf("NOPE")))
        assertNotNull(exerciseTagsProblem(listOf("delay")))
        assertNotNull(exerciseTagsProblem(listOf("DELAY", "DELAY")))
    }

    @Test
    fun onlyOneDifficulty() {
        assertNotNull(exerciseTagsProblem(listOf("EASY", "HARD")))
        assertNull(exerciseTagsProblem(listOf("DEFENSIVE_TRANSITION", "ATTACKING_TRANSITION", "EASY")))
    }

    @Test
    fun anotherSportsTagIsStillValid() {
        assertNull(exerciseTagsProblem(listOf("FLYING_GOALKEEPER", "HEADING")))
    }
}
