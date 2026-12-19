package com.sportssoftw.squadcall.presentation.ui.matchdetails

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.matchreport.ObservedBadgeStyle
import com.sportssoftw.squadcall.presentation.ui.matchreport.ObservedPlayerRow
import com.sportssoftw.squadcall.presentation.ui.matchreport.SecondaryText
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.md_watch_empty
import squadcall.app.shared.generated.resources.md_watch_title

/**
 * The pre-kickoff sections that sit in tabs: the match's Details, its Call-up, and the players to watch
 * (the Opponent tab, for the report's readers). The phone shows all of them as tabs; a wide screen keeps
 * Details on the left and puts the rest in tabs on the right.
 */
internal enum class PreMatchTab { DETAILS, CALL_UP, WATCH }

/**
 * The tabs to show. The players-to-watch tab exists only for whoever the server lets see it
 * ([canSeePlayersToWatch]: before kickoff, the report's readers). A wide screen's right column has no
 * tab row when only the call-up is left.
 */
internal fun preMatchTabs(wide: Boolean, canSeePlayersToWatch: Boolean): List<PreMatchTab> {
    val watch = if (canSeePlayersToWatch) listOf(PreMatchTab.WATCH) else emptyList()
    return if (wide) listOf(PreMatchTab.CALL_UP) + watch else listOf(PreMatchTab.DETAILS, PreMatchTab.CALL_UP) + watch
}

/**
 * The opponent's players to watch for this match, the server's pre-match list (most recent first, up to
 * five). Each row is the report's row without its menu. Empty: a line saying where players come from.
 */
@Composable
internal fun PlayersToWatchSection(details: MatchDetails, onOpenPlayer: (playerId: String) -> Unit) {
    val players = details.playersToWatch
    SectionHeader(
        title = stringResource(Res.string.md_watch_title),
        pill = details.playersToWatchCount.takeIf { it > 0 }?.toString(),
        first = true
    )
    // The card has no padding of its own, so each row's ripple spans the whole card width.
    SectionCard(contentPadding = PaddingValues(0.dp)) {
        if (players.isEmpty()) {
            Text(
                stringResource(Res.string.md_watch_empty, details.opponent.shortName ?: details.opponent.name),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)
            )
        } else {
            players.forEachIndexed { index, summary ->
                if (index > 0) HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = CarbonGray.copy(alpha = 0.1f)
                )
                ObservedPlayerRow(
                    summary = summary,
                    modifier = Modifier.fillMaxWidth(),
                    badgeStyle = ObservedBadgeStyle.PRE_MATCH,
                    onOpen = { onOpenPlayer(summary.player.id) },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }
}
