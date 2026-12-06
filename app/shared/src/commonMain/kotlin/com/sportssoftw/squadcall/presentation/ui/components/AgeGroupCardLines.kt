package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepGreen
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import org.jetbrains.compose.resources.painterResource
import squadcall.app.shared.generated.resources.ic_calendar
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

/**
 * A card's bottom strip with its next game, under a hairline: a green calendar and "Próximo jogo · Sáb 14 nov ·
 * 14:30 · vs Benfica" (the coach app's age group cards, the clubs app's team cards). Full width: put it outside
 * the card's padding.
 */
@Composable
fun NextGameStrip(dateTime: Instant, opponentName: String) {
    HorizontalDivider(color = CarbonGray.copy(alpha = 0.08f))
    Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(painterResource(Res.drawable.ic_calendar), contentDescription = null, tint = PitchGreen, modifier = Modifier.size(14.dp))
        Text(
            nextGameLine(dateTime, opponentName),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = DeepGreen,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
