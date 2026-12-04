package com.sportssoftw.squadcall.coach.presentation.ui.space

import androidx.compose.runtime.Composable
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.SpaceNextMatch
import com.sportssoftw.squadcall.presentation.ui.components.weekdayDateLabel
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.coach.generated.resources.Res
import squadcall.app.coach.generated.resources.space_details_no_teams
import squadcall.app.coach.generated.resources.space_details_teams

// The lines an age group's card shows, on Home and on the space's screen: its birth years, its teams and the
// date of its next game.

/** "Equipa A", "Equipas A, B", or none yet. */
@Composable
internal fun teamsLine(teams: List<String>): String = when (teams.size) {
    0 -> stringResource(Res.string.space_details_no_teams)
    else -> pluralStringResource(Res.plurals.space_details_teams, teams.size, teams.joinToString(", "))
}

@Composable
internal fun nextGameDate(match: SpaceNextMatch): String =
    weekdayDateLabel(match.dateTime.toLocalDateTime(TimeZone.currentSystemDefault()).date)

/** "2015", or "2015–2016" for a two-year age group. */
internal fun bornYears(ageGroup: AgeGroup): String =
    if (ageGroup.startYear == ageGroup.endYear) ageGroup.endYear.toString()
    else "${minOf(ageGroup.startYear, ageGroup.endYear)}–${maxOf(ageGroup.startYear, ageGroup.endYear)}"
