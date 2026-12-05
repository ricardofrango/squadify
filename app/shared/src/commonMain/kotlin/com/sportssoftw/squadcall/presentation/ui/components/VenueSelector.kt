package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.MatchVenue
import com.sportssoftw.squadcall.model.ourSideFirst
import com.sportssoftw.squadcall.model.Opponent
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.venue_away
import squadcall.app.shared.generated.resources.venue_home
import squadcall.app.shared.generated.resources.venue_neutral

fun MatchVenue.labelRes(): StringResource = when (this) {
    MatchVenue.HOME -> Res.string.venue_home
    MatchVenue.AWAY -> Res.string.venue_away
    MatchVenue.NEUTRAL -> Res.string.venue_neutral
}

/**
 * Home / Away / Neutral, side by side like the halves picker. [selected] null shows none picked: a new
 * match has no default. [error] paints the border red (scheduling was tapped without one).
 */
@Composable
fun VenueSelector(selected: MatchVenue?, onSelected: (MatchVenue) -> Unit, modifier: Modifier = Modifier, error: Boolean = false) {
    Box(modifier.fillMaxWidth()) {
        ChoiceSegments(
            options = MatchVenue.entries,
            selected = selected,
            label = { stringResource(it.labelRes()) },
            onSelected = onSelected
        )
        if (error) Box(
            Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(12.dp))
                .border(1.5.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(12.dp))
        )
    }
}

/**
 * Where a match at [venue] is played, to prefill its location: the club's ground at home
 * ([clubLocation]), the opponent's away, nothing on neutral ground. The user can still edit it.
 */
fun venueLocation(venue: MatchVenue, clubLocation: String?, opponent: Opponent?): String = when (venue) {
    MatchVenue.HOME -> clubLocation.orEmpty()
    MatchVenue.AWAY -> opponent?.let { it.stadiumAddress ?: it.stadiumName }.orEmpty()
    MatchVenue.NEUTRAL -> ""
}

/** A score as football writes it, home side first: "2–1" ours at home or neutral, theirs first away. */
fun MatchScore.homeFirst(venue: MatchVenue, separator: String = "–"): String =
    if (venue.ourSideFirst()) "$ourScore$separator$opponentScore" else "$opponentScore$separator$ourScore"
