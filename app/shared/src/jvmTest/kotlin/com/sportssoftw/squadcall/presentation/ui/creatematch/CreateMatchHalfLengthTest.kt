package com.sportssoftw.squadcall.presentation.ui.creatematch

import com.sportssoftw.squadcall.model.SportType
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

// The half length follows the sport, the age group and the game's year: the default the form starts on.
class CreateMatchHalfLengthTest {

    private fun idle(sport: SportType, birthYear: Int, halfLength: Int?) = CreateMatchUiState.Idle(
        clubId = "c1", clubName = "CD Ribamar", ageGroupId = "ag1", ageGroupName = "Sub-15", seasonName = "26/27",
        teamFixed = false, sport = sport, ageGroupBirthYear = birthYear, halfLength = halfLength,
        date = LocalDate(2026, 9, 12), time = LocalTime(10, 30)
    )

    @Test
    fun theDefaultFollowsTheAgeGroupInTheGamesYear() {
        // Sub-15 born 2011 plays in 2026: 15 years old, so 40 minutes.
        assertEquals(40, idle(SportType.FOOTBALL, 2011, null).defaultHalfLength)
    }

    @Test
    fun futsalIsAlwaysTwentyMinutes() {
        assertEquals(20, idle(SportType.FUTSAL, 2011, null).defaultHalfLength)
    }
}
