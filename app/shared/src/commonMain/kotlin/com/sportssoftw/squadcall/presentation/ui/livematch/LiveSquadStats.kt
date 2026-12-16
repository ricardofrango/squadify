package com.sportssoftw.squadcall.presentation.ui.livematch

import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.matchTallies
import com.sportssoftw.squadcall.model.playerTallies

// What the live console's Squad tab shows per player and for the team, worked out from the match's
// events (the list the screen already has). The counting rules are common's (MatchTallies.kt: a goal
// is also a shot on goal, a shot on goal also a shot), the same ones the server's stats use.

/** One of our players' numbers in the game so far. Everything is 0 for a player with no events. */
internal data class PlayerLiveStats(
    val goals: Int = 0,
    val assists: Int = 0,
    val shots: Int = 0,
    val shotsOnGoal: Int = 0,
    val fouls: Int = 0,
    val yellowCards: Int = 0,
    val redCards: Int = 0,
    val ownGoals: Int = 0,
    /** The opponent's goals with this player in goal (MatchEvent.goalkeeperPlayerId, TECHNICAL_DECISIONS §86). */
    val conceded: Int = 0
)

/** Each player's [PlayerLiveStats] by id; players with nothing recorded aren't in the map. */
internal fun livePlayerStats(events: List<MatchEvent>): Map<String, PlayerLiveStats> {
    val own = events.filter { !it.isOpponent && it.playerId != null }.groupBy { it.playerId!! }
    val conceded = events
        .filter { it.isOpponent && it.type == EventType.GOAL && it.goalkeeperPlayerId != null }
        .groupingBy { it.goalkeeperPlayerId!! }
        .eachCount()
    return (own.keys + conceded.keys).associateWith { id ->
        val mine = own[id].orEmpty()
        val tallies = playerTallies(mine)
        PlayerLiveStats(
            goals = mine.count { it.type == EventType.GOAL },
            assists = mine.count { it.type == EventType.ASSIST },
            shots = tallies.shots,
            shotsOnGoal = tallies.shotsOnGoal,
            fouls = tallies.fouls,
            yellowCards = mine.count { it.type == EventType.YELLOW_CARD },
            redCards = mine.count { it.type == EventType.RED_CARD },
            ownGoals = mine.count { it.type == EventType.OWN_GOAL },
            conceded = conceded[id] ?: 0
        )
    }
}

/** A number for our side and for the opponent's. */
internal data class UsThem(val us: Int, val them: Int)

/** The team card on top of the Squad tab: shots, shots on goal, fouls and corners, us against them. */
internal data class TeamSummary(val shots: UsThem, val onGoal: UsThem, val fouls: UsThem, val corners: UsThem)

internal fun teamSummary(events: List<MatchEvent>): TeamSummary {
    val tallies = matchTallies(events)
    // The opponent's shots are null in a game with nothing but goals recorded; live, their goals still are shots on goal.
    val theirs = playerTallies(events.filter { it.isOpponent })
    return TeamSummary(
        shots = UsThem(tallies.ours.shots ?: 0, theirs.shots),
        onGoal = UsThem(tallies.ours.shotsOnGoal ?: 0, theirs.shotsOnGoal),
        fouls = UsThem(tallies.ours.fouls, theirs.fouls),
        corners = UsThem(tallies.ours.corners, tallies.theirs.corners)
    )
}

/** What the sort buttons order the players by; the same five columns as the strip (Minutes first). */
internal enum class LiveSquadSort { MINUTES, GOALS, ASSISTS, SHOTS, FOULS }

private fun SquadPlayerRow.value(sort: LiveSquadSort, minutes: SquadMinutes): Int = when (sort) {
    LiveSquadSort.MINUTES -> minutes.minutes(player.id)
    LiveSquadSort.GOALS -> stats.goals
    LiveSquadSort.ASSISTS -> stats.assists
    LiveSquadSort.SHOTS -> stats.shots
    LiveSquadSort.FOULS -> stats.fouls
}

private fun shirt(row: SquadPlayerRow) = row.player.shirtNumber ?: Int.MAX_VALUE

/**
 * The three groups, each ordered by [sort] on its own: a player never moves to another group. By a stat, the most
 * comes first and ties keep the default order; by Minutes it is the default order itself: the pitch and the
 * sent off with most minutes first, the bench with fewest first (who needs to come on). The default order's own
 * ties go by shirt number.
 */
internal fun DerivedSquad.sortedBy(sort: LiveSquadSort, minutes: SquadMinutes): DerivedSquad {
    val mostFirst = compareByDescending<SquadPlayerRow> { minutes.minutes(it.player.id) }.thenBy(::shirt)
    val fewestFirst = compareBy<SquadPlayerRow> { minutes.minutes(it.player.id) }.thenBy(::shirt)
    fun List<SquadPlayerRow>.ordered(default: Comparator<SquadPlayerRow>): List<SquadPlayerRow> {
        val byDefault = sortedWith(default)
        return if (sort == LiveSquadSort.MINUTES) byDefault else byDefault.sortedByDescending { it.value(sort, minutes) }
    }
    return DerivedSquad(onPitch.ordered(mostFirst), bench.ordered(fewestFirst), sentOff.ordered(mostFirst))
}
