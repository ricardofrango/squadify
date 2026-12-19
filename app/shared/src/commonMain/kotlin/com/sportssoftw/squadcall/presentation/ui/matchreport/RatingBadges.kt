package com.sportssoftw.squadcall.presentation.ui.matchreport

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.domain.OpponentPlayerRating
import com.sportssoftw.squadcall.presentation.ui.theme.LocalClubPalette
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.player_rating_fact

/**
 * The rating on a player row, as in the design: a 36×24 badge at the row's right edge, accent at 10%,
 * the number in the accent with tabular figures. Screen readers read "Avaliação 6.5".
 */
@Composable
internal fun RatingBadge(rating: Double) {
    val accent = LocalClubPalette.current.accent
    val text = OpponentPlayerRating.format(rating)
    val description = stringResource(Res.string.player_rating_fact, text)
    Box(
        modifier = Modifier
            .width(36.dp)
            .height(24.dp)
            .background(accent.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            color = accent,
            maxLines = 1
        )
    }
}

/** The rating as a chip among the player's facts on the detail screen, in the accent. */
@Composable
internal fun RatingChip(rating: Double) {
    val accent = LocalClubPalette.current.accent
    Text(
        stringResource(Res.string.player_rating_fact, OpponentPlayerRating.format(rating)),
        modifier = Modifier.background(accent.copy(alpha = 0.10f), RoundedCornerShape(13.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Bold,
        color = accent
    )
}
