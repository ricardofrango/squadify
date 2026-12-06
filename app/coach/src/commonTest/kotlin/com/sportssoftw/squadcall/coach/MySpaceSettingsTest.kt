package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.presentation.ui.space.settingsAgeGroups
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.SpaceAgeGroup
import com.sportssoftw.squadcall.model.SpaceDetails
import com.sportssoftw.squadcall.model.SpacePlan
import com.sportssoftw.squadcall.model.SportType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

// "O meu espaço" › Definições: the space's age groups, as its "Escalões deste espaço" list shows them.
class MySpaceSettingsTest {
    private val space = Club(id = "s", name = "Espaço de Ana", status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL)

    private fun ageGroup(id: String, name: String, year: Int, locked: Boolean = false) = SpaceAgeGroup(
        AgeGroup(id = id, clubId = "s", name = name, seasonId = "26", startYear = year, endYear = year, teamSize = 7),
        teams = emptyList(),
        locked = locked
    )

    @Test
    fun settingsListsTheSpacesAgeGroupsByName() {
        val details = SpaceDetails(
            space = space,
            isOwner = true,
            plan = SpacePlan("PRO"),
            ageGroups = listOf(
                ageGroup("11", "Povoense - Sub 11", 2015),
                ageGroup("b9", "benfica - Sub 9", 2017, locked = true),
                ageGroup("9", "Povoense - Sub 9", 2017)
            )
        )

        // By name, case-insensitive, numbers as numbers ("Sub 9" before "Sub 11"); a locked one keeps its place.
        assertEquals(listOf("b9", "9", "11"), settingsAgeGroups(details).map { it.ageGroup.id })
    }
}
