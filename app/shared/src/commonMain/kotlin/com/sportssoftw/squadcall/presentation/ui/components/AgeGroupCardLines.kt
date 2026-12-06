package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.runtime.Composable
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.presentation.ui.training.hhmm
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.ag_card_born
import squadcall.app.shared.generated.resources.ag_card_next_game
import squadcall.app.shared.generated.resources.ag_card_no_teams
import squadcall.app.shared.generated.resources.ag_card_teams
import kotlin.time.Instant

// The lines an age group's card shows in the age groups lists (the coach app's Home and space screen, the clubs
// app's Age groups tab): its birth years, its teams and its next game.

/** "2015", or "2015–2016" for a two-year age group. */
fun bornYears(ageGroup: AgeGroup): String =
    if (ageGroup.startYear == ageGroup.endYear) ageGroup.endYear.toString()
    else "${minOf(ageGroup.startYear, ageGroup.endYear)}–${maxOf(ageGroup.startYear, ageGroup.endYear)}"

/** "Nascidos em 2015". */
@Composable
fun bornLine(ageGroup: AgeGroup): String = stringResource(Res.string.ag_card_born, bornYears(ageGroup))

/** "1 equipa · A", "3 equipas · A, B, C", or none yet. */
@Composable
fun teamsLine(teams: List<String>): String = when (teams.size) {
    0 -> stringResource(Res.string.ag_card_no_teams)
    else -> pluralStringResource(Res.plurals.ag_card_teams, teams.size, teams.size, teams.joinToString(", "))
}

/** When a game kicks off, in the phone's time zone: "Sáb 14 nov · 14:30". */
@Composable
fun kickoffLabel(dateTime: Instant): String {
    val kickoff = dateTime.toLocalDateTime(TimeZone.currentSystemDefault())
    return "${weekdayDateLabel(kickoff.date)} · ${kickoff.time.hhmm()}"
}

/** "Próximo jogo · Sáb 14 nov · 14:30 · vs Benfica". */
@Composable
fun nextGameLine(dateTime: Instant, opponentName: String): String =
    stringResource(Res.string.ag_card_next_game, kickoffLabel(dateTime), opponentName)
