package com.sportssoftw.squadcall.presentation.ui.matchreport

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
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
import squadcall.app.shared.generated.resources.player_menu_remove_sub
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
import squadcall.app.shared.generated.resources.report_observed_seen
import squadcall.app.shared.generated.resources.report_observed_seen_one
import squadcall.app.shared.generated.resources.report_observed_title
import squadcall.app.shared.generated.resources.report_observed_unnamed
import squadcall.app.shared.generated.resources.report_observed_unnamed_plain

/** What a reader who may edit can do with the game's players. Null for a viewer: no add, no edit. */
data class ObservedPlayerActions(
    val onAdd: () -> Unit,
    val onEdit: (OpponentPlayerSummary) -> Unit,
    val onRemove: (String) -> Unit,
    val opponentName: String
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
 * rows, e.g. the "Neste jogo" tag.
 */
@Composable
internal fun ObservedPlayerRow(
    summary: OpponentPlayerSummary,
    modifier: Modifier = Modifier,
    actions: ObservedPlayerActions? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val player = summary.player
    val number = player.shirtNumber?.toString()
    val name = player.name?.takeIf { it.isNotBlank() }
        ?: if (number == null) stringResource(Res.string.report_observed_unnamed_plain)
        else stringResource(Res.string.report_observed_unnamed, number)
    val details = listOfNotNull(player.birthYear?.toString(), player.position?.let { positionLabel(it) })
        .joinToString(" · ")
    val lastSeen = summary.lastSeen?.let { seen ->
        val date = seen.dateTime.toLocalDateTime(TimeZone.currentSystemDefault()).date
        if (summary.gamesSeen == 1) stringResource(Res.string.report_observed_seen_one, shortDateLabel(date))
        else stringResource(Res.string.report_observed_seen, summary.gamesSeen, shortDateLabel(date))
    }

    var menuOpen by remember { mutableStateOf(false) }
    val rowModifier = if (actions == null) modifier else modifier.clickable { actions.onEdit(summary) }
    Row(modifier = rowModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        NumberBadge(number)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
        if (trailing != null) trailing()
        if (actions != null) {
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(Res.drawable.ic_more), stringResource(Res.string.cd_more_options), tint = SecondaryText)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.background(Color.White)) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.player_menu_edit), color = MaterialTheme.colorScheme.onSurface) },
                        onClick = { menuOpen = false; actions.onEdit(summary) }
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(stringResource(Res.string.player_menu_remove), color = MaterialTheme.colorScheme.error)
                                Text(
                                    stringResource(Res.string.player_menu_remove_sub, actions.opponentName),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SecondaryText
                                )
                            }
                        },
                        onClick = { menuOpen = false; actions.onRemove(player.id) }
                    )
                }
            }
        }
    }
}

/** The shirt number in a circle; empty when the coach hasn't written one. */
@Composable
private fun NumberBadge(number: String?) {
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
