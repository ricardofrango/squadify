package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.model.FullStatsLine
import com.sportssoftw.squadcall.model.FullStatsMatch
import com.sportssoftw.squadcall.model.FullStatsTraining
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.PlayerPosition
import com.sportssoftw.squadcall.model.TeamSeasonPlayer
import com.sportssoftw.squadcall.model.TrainingRating
import com.sportssoftw.squadcall.presentation.ui.callup.CallUpColumn
import com.sportssoftw.squadcall.presentation.ui.callup.CallUpOrder
import com.sportssoftw.squadcall.presentation.ui.callup.CallUpPeriod
import com.sportssoftw.squadcall.presentation.ui.callup.callUpRows
import com.sportssoftw.squadcall.presentation.ui.callup.defaultCallUpOrder
import com.sportssoftw.squadcall.presentation.ui.callup.finalRankings
import com.sportssoftw.squadcall.presentation.ui.callup.range
import com.sportssoftw.squadcall.presentation.ui.callup.startersLeaving
import com.sportssoftw.squadcall.presentation.ui.callup.tapped
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals

// The call-up table's periods, sorting, position filter and rankings (pure logic).
class CallUpTableTest {
    private val today = LocalDate(2026, 12, 4)

    private fun player(id: String, first: String, position: PlayerPosition? = null) =
        Player(id = id, clubId = "c", firstName = first, lastName = "Silva", birthDate = LocalDate(2011, 1, 1), active = true, position = position)

    private fun ids(rows: List<com.sportssoftw.squadcall.presentation.ui.callup.CallUpTableRow>) = rows.map { it.player.id }

    @Test
    fun lastSevenDaysEndsToday() {
        assertEquals(LocalDate(2026, 11, 28) to today, CallUpPeriod.LAST_7_DAYS.range(today, null, null))
    }

    @Test
    fun lastMonthIsThirtyDays() {
        assertEquals(LocalDate(2026, 11, 5) to today, CallUpPeriod.LAST_MONTH.range(today, null, null))
    }

    @Test
    fun seasonIsOpen() {
        assertEquals(null to null, CallUpPeriod.SEASON.range(today, null, null))
    }

    @Test
    fun customUsesTheGivenDates() {
        val from = LocalDate(2026, 10, 1)
        assertEquals(from to today, CallUpPeriod.CUSTOM.range(today, from, today))
    }

    @Test
    fun opensOnRankingWhenShown() {
        assertEquals(CallUpOrder(CallUpColumn.RANKING, true), defaultCallUpOrder(true))
        assertEquals(CallUpOrder(CallUpColumn.POSITION, false), defaultCallUpOrder(false))
    }

    @Test
    fun tappingTheSameColumnReverses() {
        assertEquals(CallUpOrder(CallUpColumn.RANKING, false), CallUpOrder(CallUpColumn.RANKING, true).tapped(CallUpColumn.RANKING))
        assertEquals(CallUpOrder(CallUpColumn.NAME, true), CallUpOrder(CallUpColumn.NAME, false).tapped(CallUpColumn.NAME))
    }

    @Test
    fun tappingNameStartsAscending() {
        val start = CallUpOrder(CallUpColumn.RANKING, true)
        assertEquals(CallUpOrder(CallUpColumn.NAME, false), start.tapped(CallUpColumn.NAME))
        assertEquals(CallUpOrder(CallUpColumn.POSITION, false), start.tapped(CallUpColumn.POSITION))
        assertEquals(CallUpOrder(CallUpColumn.RANKING, true), CallUpOrder(CallUpColumn.NAME, false).tapped(CallUpColumn.RANKING))
    }

    @Test
    fun unratedStayLastBothWays() {
        val candidates = listOf(player("a", "Ana"), player("b", "Bia"), player("c", "Cris"))
        val rankings = mapOf("a" to 8.4, "b" to null, "c" to 6.1)
        assertEquals(listOf("a", "c", "b"), ids(callUpRows(candidates, rankings, emptySet(), null, CallUpOrder(CallUpColumn.RANKING, true))))
        assertEquals(listOf("c", "a", "b"), ids(callUpRows(candidates, rankings, emptySet(), null, CallUpOrder(CallUpColumn.RANKING, false))))
    }

    @Test
    fun noPositionStaysLastBothWays() {
        val candidates = listOf(player("a", "Ana"), player("b", "Bia", PlayerPosition.STRIKER), player("c", "Cris", PlayerPosition.GOALKEEPER))
        assertEquals(listOf("c", "b", "a"), ids(callUpRows(candidates, emptyMap(), emptySet(), null, CallUpOrder(CallUpColumn.POSITION, false))))
        assertEquals(listOf("b", "c", "a"), ids(callUpRows(candidates, emptyMap(), emptySet(), null, CallUpOrder(CallUpColumn.POSITION, true))))
    }

    @Test
    fun tiesAndNamesSortByFullNameIgnoringCase() {
        val candidates = listOf(player("b", "bruno"), player("a", "Ana"), player("c", "Carla"))
        val rankings = mapOf("a" to 7.0, "b" to 7.0, "c" to 7.0)
        assertEquals(listOf("a", "b", "c"), ids(callUpRows(candidates, rankings, emptySet(), null, CallUpOrder(CallUpColumn.RANKING, true))))
        assertEquals(listOf("a", "b", "c"), ids(callUpRows(candidates, rankings, emptySet(), null, CallUpOrder(CallUpColumn.NAME, false))))
        assertEquals(listOf("c", "b", "a"), ids(callUpRows(candidates, rankings, emptySet(), null, CallUpOrder(CallUpColumn.NAME, true))))
    }

    @Test
    fun positionFilterShowsOnlyThatPosition() {
        val candidates = listOf(player("d", "Dani", PlayerPosition.DEFENDER), player("g", "Gil", PlayerPosition.GOALKEEPER), player("n", "Nuno"))
        val order = CallUpOrder(CallUpColumn.NAME, false)
        assertEquals(listOf("d"), ids(callUpRows(candidates, emptyMap(), emptySet(), PlayerPosition.DEFENDER, order)))
        assertEquals(setOf("d", "g", "n"), ids(callUpRows(candidates, emptyMap(), emptySet(), null, order)).toSet())
    }

    @Test
    fun aStarterIsMarked() {
        val rows = callUpRows(listOf(player("p1", "Ana"), player("p2", "Bia")), emptyMap(), setOf("p1"), null, CallUpOrder(CallUpColumn.NAME, false))
        assertEquals(listOf(true, false), rows.map { it.starter })
    }

    @Test
    fun sortingDoesNotDependOnWhoIsStarter() {
        val candidates = listOf(player("a", "Ana"), player("b", "Bia"))
        val order = CallUpOrder(CallUpColumn.NAME, false)
        assertEquals(ids(callUpRows(candidates, emptyMap(), emptySet(), null, order)), ids(callUpRows(candidates, emptyMap(), setOf("b"), null, order)))
    }

    @Test
    fun startersLeavingAreTheUntickedStarters() {
        assertEquals(setOf("b"), startersLeaving(setOf("a", "b"), setOf("a", "c")))
    }

    @Test
    fun rankingsComeFromTheFinalRating() {
        val day = LocalDate(2026, 11, 20)
        val data = FullStatsData(
            title = "Sub-11", ageGroupId = "ag", seasonId = "s", seasonName = "2026/27",
            seasonStart = LocalDate(2026, 9, 1), seasonEnd = LocalDate(2027, 6, 30),
            teams = emptyList(),
            matches = listOf(FullStatsMatch("m1", "t", day.atStartOfDayIn(TimeZone.currentSystemDefault()).plus(kotlin.time.Duration.parse("12h")), null, 1, 0)),
            lines = listOf(FullStatsLine("m1", "p1", started = true, minutesPlayed = 60, goals = 0, assists = 0, yellowCards = 0, redCards = 0, rating = 8)),
            trainings = listOf(FullStatsTraining("tr1", day, listOf(TrainingRating("p1", 6.0)))),
            players = listOf(TeamSeasonPlayer("p1", "Ana Silva")),
            canSeeRatings = true
        )
        assertEquals(7.0, data.finalRankings(LocalDate(2026, 11, 1), today)["p1"])
    }
}
