package com.sportssoftw.squadcall.presentation.ui.opponents

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.components.shortDateLabel
import com.sportssoftw.squadcall.presentation.ui.matchreport.ObservedBadgeStyle
import com.sportssoftw.squadcall.presentation.ui.matchreport.NumberBadge
import com.sportssoftw.squadcall.presentation.ui.matchreport.RatingBadge
import com.sportssoftw.squadcall.presentation.ui.matchreport.SecondaryText
import com.sportssoftw.squadcall.presentation.ui.matchreport.positionLabel
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_retry
import squadcall.app.shared.generated.resources.ic_chevron_right
import squadcall.app.shared.generated.resources.opp_players_empty
import squadcall.app.shared.generated.resources.opp_players_error
import squadcall.app.shared.generated.resources.opp_players_games_short
import squadcall.app.shared.generated.resources.opp_players_seen_line
import squadcall.app.shared.generated.resources.opp_players_title
import squadcall.app.shared.generated.resources.report_observed_unnamed
import squadcall.app.shared.generated.resources.report_observed_unnamed_plain

sealed class OpponentPlayersUiState {
    data object Loading : OpponentPlayersUiState()
    data object Error : OpponentPlayersUiState()
    data class Idle(val players: List<OpponentPlayerSummary>) : OpponentPlayersUiState()
}

/** The opponent's referenced players, the details screen's Players tab (the server's suggestions list). */
class OpponentPlayersViewModel(
    private val repository: OpponentPlayerRepository
) : ViewModel() {

    private val _state = MutableStateFlow<OpponentPlayersUiState>(OpponentPlayersUiState.Loading)
    val state: StateFlow<OpponentPlayersUiState> = _state.asStateFlow()

    private var opponentId: String? = null
    private var job: Job? = null

    /** Loads the list once per opponent; [force] loads again (pull-to-refresh, retry). */
    fun load(opponentId: String, force: Boolean = false) {
        if (!force && this.opponentId == opponentId && (job?.isActive == true || _state.value is OpponentPlayersUiState.Idle)) return
        this.opponentId = opponentId
        _state.value = OpponentPlayersUiState.Loading
        job = viewModelScope.launch {
            _state.value = try {
                OpponentPlayersUiState.Idle(repository.suggestions(opponentId, null, null))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                OpponentPlayersUiState.Error
            }
        }
    }

    fun retry() {
        opponentId?.let { load(it, force = true) }
    }
}

/** The "Jogadores referenciados" card: each saved player, tapped to its details. */
@Composable
fun ReferencedPlayersCard(
    state: OpponentPlayersUiState,
    onOpenPlayer: (playerId: String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        OpponentPlayersUiState.Loading -> Box(modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = PitchGreen)
        }
        OpponentPlayersUiState.Error -> SectionCard(modifier = modifier) {
            Text(stringResource(Res.string.opp_players_error), style = MaterialTheme.typography.bodyMedium, color = SecondaryText)
            TextButton(onClick = onRetry) { Text(stringResource(Res.string.btn_retry)) }
        }
        is OpponentPlayersUiState.Idle -> SectionCard(modifier = modifier, contentPadding = PaddingValues(0.dp)) {
            Text(
                stringResource(Res.string.opp_players_title).uppercase(),
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = SecondaryText
            )
            if (state.players.isEmpty()) {
                Text(
                    stringResource(Res.string.opp_players_empty),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SecondaryText
                )
            } else {
                state.players.forEachIndexed { index, summary ->
                    if (index > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = CarbonGray.copy(alpha = 0.1f))
                    ReferencedPlayerRow(summary, onClick = { onOpenPlayer(summary.player.id) })
                }
            }
        }
    }
}

@Composable
private fun ReferencedPlayerRow(summary: OpponentPlayerSummary, onClick: () -> Unit) {
    val player = summary.player
    val number = player.shirtNumber?.toString()
    val named = !player.name.isNullOrBlank()
    val name = player.name?.takeIf { it.isNotBlank() }
        ?: if (number == null) stringResource(Res.string.report_observed_unnamed_plain)
        else stringResource(Res.string.report_observed_unnamed, number)
    val facts = listOfNotNull(player.birthYear?.toString(), player.position?.let { positionLabel(it) }).joinToString(" · ")
    val lastSeen = summary.lastSeen?.dateTime?.toLocalDateTime(TimeZone.currentSystemDefault())?.date
    val games = pluralStringResource(Res.plurals.opp_players_games_short, summary.gamesSeen, summary.gamesSeen)
    val seen = lastSeen?.let { stringResource(Res.string.opp_players_seen_line, games, shortDateLabel(it)) } ?: games

    // Clickable before the padding, so the ripple covers the whole row.
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NumberBadge(number, ObservedBadgeStyle.PRE_MATCH)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (named) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (named) Color(0xFF121212) else SecondaryText
            )
            if (facts.isNotEmpty()) {
                Text(facts, style = MaterialTheme.typography.bodySmall, color = SecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(seen, style = MaterialTheme.typography.bodySmall, color = SecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        player.rating?.let {
            Spacer(Modifier.width(8.dp))
            RatingBadge(it)
        }
        Icon(painterResource(Res.drawable.ic_chevron_right), null, tint = Color(0x73121212), modifier = Modifier.size(20.dp))
    }
}
