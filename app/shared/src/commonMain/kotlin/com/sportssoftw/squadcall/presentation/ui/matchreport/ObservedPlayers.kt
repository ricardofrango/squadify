package com.sportssoftw.squadcall.presentation.ui.matchreport

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.jetbrains.compose.resources.painterResource
import squadcall.app.shared.generated.resources.cd_more_options
import squadcall.app.shared.generated.resources.ic_more
import squadcall.app.shared.generated.resources.player_menu_edit
import squadcall.app.shared.generated.resources.player_menu_remove
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import squadcall.app.shared.generated.resources.ic_player
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.presentation.ui.components.SecondaryButton
import com.sportssoftw.squadcall.presentation.ui.components.shortDateLabel
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.label_position_defender
import squadcall.app.shared.generated.resources.label_position_goalkeeper
import squadcall.app.shared.generated.resources.label_position_midfield
import squadcall.app.shared.generated.resources.label_position_striker
import squadcall.app.shared.generated.resources.label_position_winger
import squadcall.app.shared.generated.resources.player_observed_add
import squadcall.app.shared.generated.resources.report_observed_empty
import squadcall.app.shared.generated.resources.observed_last_seen
import squadcall.app.shared.generated.resources.report_observed_title
import squadcall.app.shared.generated.resources.report_observed_unnamed
import squadcall.app.shared.generated.resources.report_observed_unnamed_plain

/** What a reader who may edit can do with the game's players. Null for a viewer: no add, no edit. */
data class ObservedPlayerActions(
    val onAdd: () -> Unit,
    val onEdit: (OpponentPlayerSummary) -> Unit,
    val onRemove: (String) -> Unit
)

/**
 * "Jogadores a observar": the opponent's players the coach has scouted, shown on the report's Opponent
 * tab (and later on the pre-match screen). Rows are the same wherever they appear.
 */
@Composable
internal fun ObservedPlayersSection(players: List<OpponentPlayerSummary>, actions: ObservedPlayerActions?) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(stringResource(Res.string.report_observed_title))
        if (players.isEmpty()) {
            Text(
                stringResource(Res.string.report_observed_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText
            )
        } else {
            players.forEach { ObservedPlayerRow(it, actions = actions) }
        }
        if (actions != null) {
            SecondaryButton(
                text = stringResource(Res.string.player_observed_add),
                onClick = actions.onAdd,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp
            )
        }
    }
}

/**
 * One scouted player. With [actions] the row opens the edit sheet; [trailing] is for the add sheet's
 * rows, e.g. the "+" or "−" button in the add sheet.
 */
/** How the shirt number is drawn: the report's tinted circle, or the pre-match design's dark circle. */
internal enum class ObservedBadgeStyle { REPORT, PRE_MATCH }

@Composable
internal fun ObservedPlayerRow(
    summary: OpponentPlayerSummary,
    modifier: Modifier = Modifier,
    badgeStyle: ObservedBadgeStyle = ObservedBadgeStyle.REPORT,
    /** Opens the player's details (the pre-match list). Ignored when [actions] is set. */
    onOpen: (() -> Unit)? = null,
    actions: ObservedPlayerActions? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** Inside the clickable area, so a tap's ripple covers the padding too. */
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val player = summary.player
    val number = player.shirtNumber?.toString()
    val name = player.name?.takeIf { it.isNotBlank() }
        ?: if (number == null) stringResource(Res.string.report_observed_unnamed_plain)
        else stringResource(Res.string.report_observed_unnamed, number)
    val details = listOfNotNull(player.birthYear?.toString(), player.position?.let { positionLabel(it) })
        .joinToString(" · ")
    val lastDate = summary.lastSeen?.let { seen -> seen.dateTime.toLocalDateTime(TimeZone.currentSystemDefault()).date }
    val lastSeen = lastDate?.let { stringResource(Res.string.observed_last_seen, shortDateLabel(it)) }

    var menuOpen by remember { mutableStateOf(false) }
    val rowModifier = when {
        actions != null -> modifier.clickable { actions.onEdit(summary) }
        onOpen != null -> modifier.clickable { onOpen() }
        else -> modifier
    }
    Row(modifier = rowModifier.fillMaxWidth().padding(contentPadding), verticalAlignment = Alignment.Top) {
        NumberBadge(number, badgeStyle)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (player.name.isNullOrBlank()) FontWeight.Medium else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            if (details.isNotEmpty()) {
                Text(details, style = MaterialTheme.typography.bodyMedium, color = SecondaryText)
            }
            if (player.notes?.isNotBlank() == true) {
                Text(
                    player.notes.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SecondaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (lastSeen != null) {
                Text(lastSeen, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
            }
        }
        player.rating?.let {
            Spacer(Modifier.width(8.dp))
            RatingBadge(it)
        }
        if (trailing != null) {
            // Room between the rating and the trailing button, so the two never touch.
            Spacer(Modifier.width(16.dp))
            trailing()
        }
        if (actions != null) {
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(Res.drawable.ic_more), stringResource(Res.string.cd_more_options), tint = SecondaryText)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.background(Color.White)) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.player_menu_edit), color = DeepCarbon) },
                        onClick = { menuOpen = false; actions.onEdit(summary) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.player_menu_remove), color = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; actions.onRemove(player.id) }
                    )
                }
            }
        }
    }
}

/** The shirt number in a circle; empty when the coach hasn't written one. */
@Composable
internal fun NumberBadge(number: String?, style: ObservedBadgeStyle) {
    if (style == ObservedBadgeStyle.PRE_MATCH) {
        // Design: a dark circle with the number in white; no number is a dashed ring with a player icon.
        val dark = Color(0xFF1C1C1E)
        Box(
            modifier = Modifier
                .size(40.dp)
                .then(
                    if (number != null) Modifier.background(dark, CircleShape)
                    else Modifier.drawBehind {
                        drawCircle(
                            color = dark.copy(alpha = 0.3f),
                            radius = size.minDimension / 2 - 0.75.dp.toPx(),
                            style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
                        )
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (number != null) {
                Text(number, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = Color.White)
            } else {
                Icon(painterResource(Res.drawable.ic_player), null, tint = dark.copy(alpha = 0.45f), modifier = Modifier.size(20.dp))
            }
        }
        return
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(if (number == null) Color.Transparent else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            number ?: "—",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
internal fun positionLabel(position: OpponentPlayerPosition): String = stringResource(
    when (position) {
        OpponentPlayerPosition.GOALKEEPER -> Res.string.label_position_goalkeeper
        OpponentPlayerPosition.DEFENDER -> Res.string.label_position_defender
        OpponentPlayerPosition.MIDFIELD -> Res.string.label_position_midfield
        OpponentPlayerPosition.WINGER -> Res.string.label_position_winger
        OpponentPlayerPosition.STRIKER -> Res.string.label_position_striker
    }
)
