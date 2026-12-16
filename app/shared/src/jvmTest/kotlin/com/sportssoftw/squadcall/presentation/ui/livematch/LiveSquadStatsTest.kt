package com.sportssoftw.squadcall.presentation.ui.livematch

import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.PlayerMinutes
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class LiveSquadStatsTest {
    private var next = 0
    private fun event(type: EventType, playerId: String? = null, isOpponent: Boolean = false, goalkeeper: String? = null) =
        MatchEvent("e${next++}", "m1", type, 10, playerId, isOpponent = isOpponent, createdAt = Instant.fromEpochMilliseconds(next.toLong()), goalkeeperPlayerId = goalkeeper)

    // ---- Per-player stats ----

    @Test
    fun aGoalIsAlsoAShotOnGoalAndAShot() {
        val stats = livePlayerStats(
            listOf(event(EventType.GOAL, "a"), event(EventType.SHOT_ON_GOAL, "a"), event(EventType.SHOT, "a"))
        ).getValue("a")
        assertEquals(1, stats.goals)
        // The goal and the save are both on target; the miss only counts as a shot: 2 on target out of 3.
        assertEquals(2, stats.shotsOnGoal)
        assertEquals(3, stats.shots)
    }

    @Test
    fun assistsFoulsAndCardsAreCountedPerPlayer() {
        val stats = livePlayerStats(
            listOf(
                event(EventType.ASSIST, "a"), event(EventType.ASSIST, "a"),
                event(EventType.FOUL, "a"), event(EventType.FOUL, "b"),
                event(EventType.YELLOW_CARD, "a"), event(EventType.RED_CARD, "b")
            )
        )
        assertEquals(2, stats.getValue("a").assists)
        assertEquals(1, stats.getValue("a").fouls)
        assertEquals(1, stats.getValue("a").yellowCards)
        assertEquals(0, stats.getValue("a").redCards)
        assertEquals(1, stats.getValue("b").redCards)
        assertEquals(1, stats.getValue("b").fouls)
    }

    @Test
    fun anOwnGoalIsCountedOnItsOwnAndNotAsAShot() {
        val stats = livePlayerStats(listOf(event(EventType.OWN_GOAL, "a"))).getValue("a")
        assertEquals(1, stats.ownGoals)
        assertEquals(0, stats.goals)
        assertEquals(0, stats.shots)
        assertEquals(0, stats.shotsOnGoal)
    }

    @Test
    fun theOpponentsEventsAndTeamEventsAreNotAPlayersOwn() {
        val stats = livePlayerStats(
            listOf(event(EventType.SHOT, isOpponent = true), event(EventType.FOUL, isOpponent = true), event(EventType.CORNER), event(EventType.GOAL))
        )
        assertEquals(emptyMap(), stats)
    }

    @Test
    fun goalsConcededBelongToWhoeverWasInGoalForEachOne() {
        // The keeper changes mid-game: "gk1" let one in, then "gk2" two; a goal with no keeper known counts for nobody.
        val stats = livePlayerStats(
            listOf(
                event(EventType.GOAL, isOpponent = true, goalkeeper = "gk1"),
                event(EventType.GOAL, isOpponent = true, goalkeeper = "gk2"),
                event(EventType.GOAL, isOpponent = true, goalkeeper = "gk2"),
                event(EventType.GOAL, isOpponent = true)
            )
        )
        assertEquals(1, stats.getValue("gk1").conceded)
        assertEquals(2, stats.getValue("gk2").conceded)
        assertEquals(2, stats.size)
    }

    @Test
    fun aKeeperWhoLeftTheGoalKeepsHisOwnStatsAndHisConceded() {
        val stats = livePlayerStats(
            listOf(event(EventType.GOAL, isOpponent = true, goalkeeper = "gk1"), event(EventType.GOAL, "gk1"), event(EventType.ASSIST, "gk1"))
        ).getValue("gk1")
        assertEquals(1, stats.conceded)
        assertEquals(1, stats.goals)
        assertEquals(1, stats.assists)
    }

    // ---- Team summary ----

    @Test
    fun theTeamSummaryIsUsAgainstThemForShotsOnGoalFoulsAndCorners() {
        val summary = teamSummary(
            listOf(
                event(EventType.GOAL, "a"), event(EventType.SHOT, "b"), event(EventType.SHOT_ON_GOAL, "b"),
                event(EventType.FOUL, "a"), event(EventType.CORNER),
                event(EventType.SHOT, isOpponent = true), event(EventType.GOAL, isOpponent = true),
                event(EventType.FOUL, isOpponent = true), event(EventType.FOUL, isOpponent = true),
                event(EventType.CORNER, isOpponent = true), event(EventType.CORNER, isOpponent = true), event(EventType.CORNER, isOpponent = true)
            )
        )
        // Ours: the goal and the save are on target (2), plus the miss makes 3 shots. Theirs: a goal (on target) and a miss.
        assertEquals(UsThem(3, 2), summary.shots)
        assertEquals(UsThem(2, 1), summary.onGoal)
        assertEquals(UsThem(1, 2), summary.fouls)
        assertEquals(UsThem(1, 3), summary.corners)
    }

    @Test
    fun anOwnGoalIsNotOneOfOurShots() {
        val summary = teamSummary(listOf(event(EventType.OWN_GOAL, "a")))
        assertEquals(UsThem(0, 0), summary.shots)
    }

    @Test
    fun theOpponentsGoalsAloneAreTheirShotsAndShotsOnGoal() {
        // Nothing but goals recorded: matchTallies leaves their shots null, but live the summary still counts them.
        val summary = teamSummary(listOf(event(EventType.GOAL, isOpponent = true), event(EventType.GOAL, isOpponent = true)))
        assertEquals(2, summary.onGoal.them)
        assertEquals(2, summary.shots.them)
    }

    @Test
    fun anEmptyGameHasZeroEverywhere() {
        val summary = teamSummary(emptyList())
        assertEquals(TeamSummary(UsThem(0, 0), UsThem(0, 0), UsThem(0, 0), UsThem(0, 0)), summary)
    }

    // ---- Sorting ----

    private fun player(id: String, shirt: Int?) = Player(id, "c1", id, "", LocalDate(2012, 1, 1), shirtNumber = shirt, active = true)
    private fun row(id: String, shirt: Int?, stats: PlayerLiveStats = PlayerLiveStats()) = SquadPlayerRow(player(id, shirt), stats)

    private fun minutesOf(vararg pairs: Pair<String, Int>) = SquadMinutes(
        byPlayer = pairs.associate { (id, m) -> id to PlayerMinutes(id, m, onPitch = true, sentOff = false, stintMinutes = m, lastOffMinute = null, hasPlayed = m > 0) },
        elapsed = 20, share = 10.0, calledUp = pairs.size, playersOnPitch = 2
    )

    private val minutes = minutesOf("a" to 20, "b" to 12, "c" to 12, "d" to 0, "e" to 8, "f" to 8, "x" to 9, "y" to 15)
    // The groups come in an order no sort produces (most minutes last, fewest first on the pitch...), so a sort that is dropped fails.
    private val squad = DerivedSquad(
        onPitch = listOf(
            row("c", 3, PlayerLiveStats(goals = 2, assists = 1, shots = 1, shotsOnGoal = 1, fouls = 3)),
            row("a", 1, PlayerLiveStats(goals = 1, assists = 0, shots = 2, shotsOnGoal = 1, fouls = 3)),
            row("b", 2, PlayerLiveStats(goals = 2, assists = 1, shots = 5, shotsOnGoal = 2, fouls = 0))
        ),
        bench = listOf(
            row("f", 6, PlayerLiveStats(goals = 1, assists = 0, shots = 3, shotsOnGoal = 0, fouls = 1)),
            row("e", 5, PlayerLiveStats(goals = 1, assists = 2, shots = 1, shotsOnGoal = 1, fouls = 1)),
            row("d", 4, PlayerLiveStats(goals = 0))
        ),
        sentOff = listOf(
            row("x", 7, PlayerLiveStats(fouls = 1)),
            row("y", 8, PlayerLiveStats(fouls = 2))
        )
    )

    private fun DerivedSquad.ids() = Triple(onPitch.map { it.player.id }, bench.map { it.player.id }, sentOff.map { it.player.id })

    // ---- deriveSquad ----

    @Test
    fun deriveSquadAttachesEachPlayersStatsAndAPlayerWithNoEventsGetsZeros() {
        val match = Match(id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.fromEpochMilliseconds(0), status = MatchStatus.LIVE)
        val details = previewLiveDetails(match)
        val events = listOf(event(EventType.GOAL, "p7"), event(EventType.FOUL, "p7"), event(EventType.GOAL, isOpponent = true, goalkeeper = "p1"))
        val squadMinutes = squadMinutes(details, events, liveMinute = 10)
        val derived = deriveSquad(details, events, squadMinutes)
        val all = (derived.onPitch + derived.bench + derived.sentOff).associateBy { it.player.id }
        assertEquals(9, all.size)
        assertEquals(PlayerLiveStats(goals = 1, shots = 1, shotsOnGoal = 1, fouls = 1), all.getValue("p7").stats)
        assertEquals(1, all.getValue("p1").stats.conceded)
        assertEquals(PlayerLiveStats(), all.getValue("p2").stats)
        assertEquals(PlayerLiveStats(), all.getValue("p9").stats)
    }

    @Test
    fun byMinutesThePitchHasMostFirstAndTheBenchFewestFirst() {
        val (onPitch, bench, sentOff) = squad.sortedBy(LiveSquadSort.MINUTES, minutes).ids()
        assertEquals(listOf("a", "b", "c"), onPitch)
        // d 0', then e and f with 8' (shirt number breaks the tie).
        assertEquals(listOf("d", "e", "f"), bench)
        // Sent off: most minutes first, like the pitch.
        assertEquals(listOf("y", "x"), sentOff)
    }

    @Test
    fun byAStatTheMostComesFirstAndTiesKeepTheDefaultOrder() {
        // Goals: b and c have 2 (b has more minutes... both 12', shirt 2 before 3), then a with 1.
        assertEquals(listOf("b", "c", "a"), squad.sortedBy(LiveSquadSort.GOALS, minutes).onPitch.map { it.player.id })
        // On the bench by goals: e and f have 1 (e and f tie on 8', shirt 5 first), then d. Not "fewest minutes" any more.
        assertEquals(listOf("e", "f", "d"), squad.sortedBy(LiveSquadSort.GOALS, minutes).bench.map { it.player.id })
        assertEquals(listOf("b", "c", "a"), squad.sortedBy(LiveSquadSort.ASSISTS, minutes).onPitch.map { it.player.id })
        assertEquals(listOf("e", "d", "f"), squad.sortedBy(LiveSquadSort.ASSISTS, minutes).bench.map { it.player.id })
        // Shots (total): b 5, a 2, c 1.
        assertEquals(listOf("b", "a", "c"), squad.sortedBy(LiveSquadSort.SHOTS, minutes).onPitch.map { it.player.id })
        assertEquals(listOf("f", "e", "d"), squad.sortedBy(LiveSquadSort.SHOTS, minutes).bench.map { it.player.id })
        // Fouls: a and c have 3 (a has more minutes), then b.
        assertEquals(listOf("a", "c", "b"), squad.sortedBy(LiveSquadSort.FOULS, minutes).onPitch.map { it.player.id })
    }

    @Test
    fun sortingNeverMovesAPlayerToAnotherGroup() {
        LiveSquadSort.entries.forEach { sort ->
            val (onPitch, bench, sentOff) = squad.sortedBy(sort, minutes).ids()
            assertEquals(setOf("a", "b", "c"), onPitch.toSet(), "$sort")
            assertEquals(setOf("d", "e", "f"), bench.toSet(), "$sort")
            assertEquals(setOf("x", "y"), sentOff.toSet(), "$sort")
        }
    }

    @Test
    fun theSentOffAreSortedAmongThemselvesToo() {
        assertEquals(listOf("y", "x"), squad.sortedBy(LiveSquadSort.FOULS, minutes).sentOff.map { it.player.id })
    }

    @Test
    fun aPlayerWithoutAShirtNumberGoesLastAmongTies() {
        val tied = DerivedSquad(listOf(row("n", null), row("m", 9)), emptyList(), emptyList())
        assertEquals(listOf("m", "n"), tied.sortedBy(LiveSquadSort.GOALS, minutesOf("n" to 5, "m" to 5)).onPitch.map { it.player.id })
    }
}
