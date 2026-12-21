package com.sportssoftw.squadcall.presentation.ui.opponentplayer

import com.sportssoftw.squadcall.presentation.ui.components.AdBanner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.domain.OpponentPlayerRating
import com.sportssoftw.squadcall.model.OpponentPlayerAppearance
import com.sportssoftw.squadcall.model.OpponentPlayerDetails
import com.sportssoftw.squadcall.presentation.ui.components.DialogPrimaryButton
import com.sportssoftw.squadcall.presentation.ui.components.DialogSecondaryButton
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallDialog
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.labelRes
import com.sportssoftw.squadcall.presentation.ui.components.monthShortLabel
import com.sportssoftw.squadcall.presentation.ui.matchreport.PlayerSheet
import com.sportssoftw.squadcall.presentation.ui.matchreport.PlayerSheetActions
import com.sportssoftw.squadcall.presentation.ui.matchreport.RatingChip
import com.sportssoftw.squadcall.presentation.ui.matchreport.SecondaryText
import com.sportssoftw.squadcall.presentation.ui.matchreport.positionLabel
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.player_rating_of_ten
import squadcall.app.shared.generated.resources.btn_cancel
import squadcall.app.shared.generated.resources.btn_delete
import squadcall.app.shared.generated.resources.cd_delete_player
import squadcall.app.shared.generated.resources.cd_edit_player
import squadcall.app.shared.generated.resources.ic_chevron_right
import squadcall.app.shared.generated.resources.ic_delete
import squadcall.app.shared.generated.resources.ic_edit
import squadcall.app.shared.generated.resources.ic_player
import squadcall.app.shared.generated.resources.opp_player_club
import squadcall.app.shared.generated.resources.opp_player_delete_body
import squadcall.app.shared.generated.resources.opp_player_delete_failed
import squadcall.app.shared.generated.resources.opp_player_delete_title
import squadcall.app.shared.generated.resources.opp_player_error
import squadcall.app.shared.generated.resources.opp_player_no_notes
import squadcall.app.shared.generated.resources.opp_player_notes
import squadcall.app.shared.generated.resources.opp_player_seen_none
import squadcall.app.shared.generated.resources.opp_player_seen_one
import squadcall.app.shared.generated.resources.opp_player_seen_title
import squadcall.app.shared.generated.resources.opp_player_title
import squadcall.app.shared.generated.resources.report_observed_unnamed
import squadcall.app.shared.generated.resources.report_observed_unnamed_plain
import kotlinx.datetime.LocalDate

/** An opponent's scouted player: the design's detail. Edit and delete show for those the server allows. */
@Composable
fun OpponentPlayerDetailsScreen(
    playerId: String,
    onNavigateBack: () -> Unit,
    onOpenOpponent: (opponentId: String) -> Unit,
    onOpenMatch: (matchId: String) -> Unit,
    viewModel: OpponentPlayerDetailsViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsState()
    val actions by viewModel.actions.collectAsState()
    val details = (state as? OpponentPlayerDetailsUiState.Idle)?.details
    LaunchedEffect(playerId) { viewModel.load(playerId) }
    LaunchedEffect(actions.deleted) { if (actions.deleted) onNavigateBack() }

    Scaffold(
        topBar = {
            SquadcallTopBar(
                title = stringResource(Res.string.opp_player_title),
                onNavigateBack = onNavigateBack,
                actions = {
                    // Only with the server's rights; no disabled version.
                    if (details?.canEdit == true) {
                        IconButton(onClick = viewModel::openEdit) {
                            Icon(painterResource(Res.drawable.ic_edit), stringResource(Res.string.cd_edit_player), tint = Color.White)
                        }
                    }
                    if (details?.canDelete == true) {
                        IconButton(onClick = viewModel::openDelete) {
                            Icon(painterResource(Res.drawable.ic_delete), stringResource(Res.string.cd_delete_player), tint = Color.White)
                        }
                    }
                }
            )
        },
        // The ad, fixed under the content.
        bottomBar = { AdBanner(alone = true) },
        containerColor = ScreenBackground
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                OpponentPlayerDetailsUiState.Loading ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = PitchGreen)
                OpponentPlayerDetailsUiState.Error ->
                    ErrorScreen(title = stringResource(Res.string.opp_player_error), onRetry = { viewModel.retry(playerId) })
                is OpponentPlayerDetailsUiState.Idle ->
                    PlayerDetailsContent(current.details, onOpenOpponent = onOpenOpponent, onOpenMatch = onOpenMatch)
            }
        }
    }

    actions.edit?.let { sheet ->
        PlayerSheet(
            sheet = sheet,
            opponentName = details?.summary?.opponentName.orEmpty(),
            opponent = null,
            playersInGame = emptyList(),
            actions = PlayerSheetActions(
                onDismiss = viewModel::closeEdit,
                onSearchChanged = {},
                onFormChanged = viewModel::onFormChanged,
                onLinkSaved = {},
                onEditSaved = {},
                onSave = viewModel::saveEdit,
                onNewPlayer = {},
                onBackToPicker = {}
            )
        )
    }

    if (actions.confirmDelete) {
        SquadcallDialog(
            title = stringResource(Res.string.opp_player_delete_title),
            body = stringResource(if (actions.deleteFailed) Res.string.opp_player_delete_failed else Res.string.opp_player_delete_body),
            onDismiss = viewModel::closeDelete
        ) {
            // Two equal buttons side by side, as the other delete dialogs.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogSecondaryButton(stringResource(Res.string.btn_cancel), Modifier.weight(1f)) { viewModel.closeDelete() }
                DialogPrimaryButton(stringResource(Res.string.btn_delete), Modifier.weight(1f), destructive = true, enabled = !actions.deleting) {
                    viewModel.confirmDelete()
                }
            }
        }
    }
}

@Composable
private fun PlayerDetailsContent(
    details: OpponentPlayerDetails,
    onOpenOpponent: (opponentId: String) -> Unit,
    onOpenMatch: (matchId: String) -> Unit
) {
    val player = details.summary.player
    val number = player.shirtNumber?.toString()
    val name = player.name?.takeIf { it.isNotBlank() }
        ?: if (number == null) stringResource(Res.string.report_observed_unnamed_plain)
        else stringResource(Res.string.report_observed_unnamed, number)
    val facts = listOfNotNull(player.birthYear?.toString(), player.position?.let { positionLabel(it) })

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(contentPadding = PaddingValues(0.dp)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayerBadge(number)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (player.name.isNullOrBlank()) SecondaryText else Color(0xFF121212)
                    )
                    if (facts.isNotEmpty() || player.rating != null) {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            facts.forEach { fact ->
                                Text(
                                    fact,
                                    modifier = Modifier.background(Color(0x121C1C1E), RoundedCornerShape(13.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            player.rating?.let { RatingChip(it) }
                        }
                    }
                }
            }
            player.rating?.let {
                Text(
                    stringResource(Res.string.player_rating_of_ten, OpponentPlayerRating.format(it)),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SecondaryText
                )
            }
            HorizontalDivider(color = Color(0x141C1C1E))
            // The club row opens the opponent's own screen.
            Row(
                Modifier.fillMaxWidth().clickable { onOpenOpponent(player.opponentId) }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.opp_player_club), style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    Text(details.summary.opponentName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                }
                Chevron()
            }
        }

        SectionCard {
            SectionTitle(stringResource(Res.string.opp_player_notes))
            Text(
                player.notes?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.opp_player_no_notes),
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = if (player.notes.isNullOrBlank()) SecondaryText else Color(0xFF121212)
            )
        }

        SectionCard(contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 6.dp)) {
            val seen = details.appearances
            SectionTitle(
                if (seen.size == 1) stringResource(Res.string.opp_player_seen_one)
                else if (seen.isEmpty()) stringResource(Res.string.opp_player_seen_none)
                else stringResource(Res.string.opp_player_seen_title, seen.size)
            )
            seen.forEachIndexed { index, appearance ->
                if (index > 0) HorizontalDivider(color = Color(0x141C1C1E))
                AppearanceRow(appearance, onClick = { onOpenMatch(appearance.matchId) })
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = SecondaryText)
}

@Composable
private fun Chevron() {
    Icon(painterResource(Res.drawable.ic_chevron_right), null, tint = Color(0x73121212), modifier = Modifier.size(20.dp))
}

/** One game the player was seen in: its day and month, the team, the match type, the score; tapping opens the game. */
@Composable
private fun AppearanceRow(appearance: OpponentPlayerAppearance, onClick: () -> Unit) {
    val date: LocalDate = appearance.dateTime.toLocalDateTime(TimeZone.currentSystemDefault()).date
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.day.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(monthShortLabel(date).uppercase(), style = MaterialTheme.typography.labelSmall, color = SecondaryText)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(appearance.teamName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            appearance.matchType?.let {
                Text(stringResource(it.labelRes()), style = MaterialTheme.typography.bodySmall, color = SecondaryText)
            }
        }
        val ours = appearance.ourScore
        val theirs = appearance.opponentScore
        if (ours != null && theirs != null) {
            val (background, foreground) = when {
                ours > theirs -> Color(0xFFE8F5E9) to Color(0xFF1B5E20)
                ours < theirs -> Color(0xFFFDECEA) to Color(0xFFB71C1C)
                else -> Color(0x121C1C1E) to Color(0xFF121212)
            }
            Text(
                "$ours–$theirs",
                modifier = Modifier.padding(start = 8.dp).background(background, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = foreground
            )
        }
        Chevron()
    }
}

/** The shirt number in a dark circle; no number is a dashed ring with a player icon, as on the pre-match list. */
@Composable
private fun PlayerBadge(number: String?) {
    val dark = Color(0xFF1C1C1E)
    Box(
        modifier = Modifier
            .size(64.dp)
            .then(
                if (number != null) Modifier.background(dark, CircleShape)
                else Modifier.drawBehind {
                    drawCircle(
                        color = dark.copy(alpha = 0.3f),
                        radius = size.minDimension / 2 - 1.dp.toPx(),
                        style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
                    )
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (number != null) {
            Text(number, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = Color.White)
        } else {
            Icon(painterResource(Res.drawable.ic_player), null, tint = dark.copy(alpha = 0.45f), modifier = Modifier.size(30.dp))
        }
    }
}
