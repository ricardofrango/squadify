package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.model.TeamFormEntry
import com.sportssoftw.squadcall.model.TeamRecordTotals
import com.sportssoftw.squadcall.presentation.ui.teamdetails.FormSquare
import com.sportssoftw.squadcall.presentation.ui.theme.AlertRed
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SuccessGreen
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.ag_goals
import squadcall.app.shared.generated.resources.label_next
import squadcall.app.shared.generated.resources.record_form_draw
import squadcall.app.shared.generated.resources.record_form_loss
import squadcall.app.shared.generated.resources.record_form_win

/**
 * A team as a card (the age group's Home, the clubs app's Teams tab): its name, then what the caller has of
 * it. [subtitle] ("11 jogadores utilizados") under the name; on the right the staff's average [rating], or
 * else the last results' squares ([form], newest first, each opening its match); [totals] as a W/D/L line
 * with the goals; and the next game ([nextLabel]) in a "PRÓXIMO" strip, or a [footer] under it all. The whole card opens the team.
 */
@Composable
fun TeamSummaryCard(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    rating: Double? = null,
    form: List<TeamFormEntry> = emptyList(),
    onOpenMatch: (matchId: String) -> Unit = {},
    totals: TeamRecordTotals? = null,
    nextLabel: String? = null,
    // Full width under the card's content (the clubs Teams tab's NextGameStrip).
    footer: (@Composable () -> Unit)? = null
) {
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, CarbonGray.copy(alpha = 0.12f))) {
        Column {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp), color = DeepCarbon, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = StatsSecondaryText)
                    }
                }
                when {
                    rating != null -> RatingPill(rating, rating.twoDecimals(), minWidth = 40.dp, height = 32.dp, fontSize = 14.5.sp, corner = 9.dp)
                    form.isNotEmpty() -> {
                        Spacer(Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { form.forEach { FormSquare(it) { onOpenMatch(it.matchId) } } }
                    }
                }
            }
            if (totals != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WdlCount(totals.won, stringResource(Res.string.record_form_win), SuccessGreen)
                    Spacer(Modifier.width(10.dp))
                    WdlCount(totals.drawn, stringResource(Res.string.record_form_draw), DeepCarbon)
                    Spacer(Modifier.width(10.dp))
                    WdlCount(totals.lost, stringResource(Res.string.record_form_loss), AlertRed)
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(Res.string.ag_goals, totals.goalsFor, totals.goalsAgainst), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium, fontSize = 12.sp), color = StatsSecondaryText)
                }
            }
            if (nextLabel != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().background(CarbonGray.copy(alpha = 0.05f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(Res.string.label_next).uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.5.sp), color = PitchGreen)
                    Spacer(Modifier.width(8.dp))
                    Text(nextLabel, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp), color = DeepCarbon, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        footer?.invoke()
        }
    }
}

/** "6 V": a big number and its letter (wins, draws, losses). */
@Composable
fun WdlCount(value: Int, letter: String, color: Color) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black, fontSize = 20.sp), color = color)
        Spacer(Modifier.width(3.dp))
        Text(letter, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = StatsSecondaryText, modifier = Modifier.padding(bottom = 3.dp))
    }
}
