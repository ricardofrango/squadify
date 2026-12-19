package com.sportssoftw.squadcall.presentation.ui.referencedplayers

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sportssoftw.squadcall.model.OpponentChoice
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.presentation.ui.components.DialogPrimaryButton
import com.sportssoftw.squadcall.presentation.ui.components.DialogSecondaryButton
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.LoadMoreEffect
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallDialog
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.shortDateLabel
import com.sportssoftw.squadcall.presentation.ui.matchreport.NumberBadge
import com.sportssoftw.squadcall.presentation.ui.matchreport.RatingBadge
import com.sportssoftw.squadcall.presentation.ui.matchreport.ObservedBadgeStyle
import com.sportssoftw.squadcall.presentation.ui.matchreport.SecondaryText
import com.sportssoftw.squadcall.presentation.ui.matchreport.positionLabel
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.theme.LocalClubPalette
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_apply
import squadcall.app.shared.generated.resources.btn_cancel
import squadcall.app.shared.generated.resources.cd_clear_search
import squadcall.app.shared.generated.resources.filter_any
import squadcall.app.shared.generated.resources.filter_birth_year
import squadcall.app.shared.generated.resources.filter_rating
import squadcall.app.shared.generated.resources.filter_rating_title
import squadcall.app.shared.generated.resources.filter_birth_year_hint
import squadcall.app.shared.generated.resources.filter_birth_year_title
import squadcall.app.shared.generated.resources.filter_clear
import squadcall.app.shared.generated.resources.filter_opponent
import squadcall.app.shared.generated.resources.filter_opponent_title
import squadcall.app.shared.generated.resources.filter_position
import squadcall.app.shared.generated.resources.filter_position_title
import squadcall.app.shared.generated.resources.ic_chevron_right
import squadcall.app.shared.generated.resources.ic_close
import squadcall.app.shared.generated.resources.ic_expand_more
import squadcall.app.shared.generated.resources.ic_search
import squadcall.app.shared.generated.resources.label_search_referenced_players
import squadcall.app.shared.generated.resources.msg_referenced_empty_body
import squadcall.app.shared.generated.resources.msg_referenced_empty_title
import squadcall.app.shared.generated.resources.msg_referenced_load_failed
import squadcall.app.shared.generated.resources.msg_referenced_no_results_body
import squadcall.app.shared.generated.resources.msg_referenced_no_results_title
import squadcall.app.shared.generated.resources.opp_players_games_short
import squadcall.app.shared.generated.resources.opp_players_seen_line
import squadcall.app.shared.generated.resources.referenced_players_count
import squadcall.app.shared.generated.resources.report_observed_unnamed
import squadcall.app.shared.generated.resources.report_observed_unnamed_plain
import squadcall.app.shared.generated.resources.title_referenced_players

/**
 * The club's referenced players (design: Adversários › Jogadores). One list, two places: the clubs app's
 * More menu opens it as a screen ([ReferencedPlayersScreen]); the coach app's space shows it as a tab
 * ([ReferencedPlayersBrowser]). A tap opens the player's details ([onOpenPlayer]).
 */
@Composable
fun ReferencedPlayersScreen(
    clubId: String,
    onNavigateBack: () -> Unit,
    onOpenPlayer: (playerId: String) -> Unit,
    viewModel: ReferencedPlayersViewModel = koinViewModel(key = "referenced-players-screen-$clubId")
) {
    SquadcallClubTheme {
        LaunchedEffect(clubId) { viewModel.load(clubId) }
        Scaffold(
            contentWindowInsets = ScreenWindowInsets,
            containerColor = ScreenBackground,
            topBar = { SquadcallTopBar(title = stringResource(Res.string.title_referenced_players), onNavigateBack = onNavigateBack) }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().background(ScreenBackground), contentAlignment = Alignment.TopCenter) {
                ReferencedPlayersBody(viewModel, onOpenPlayer, listBottomPadding = ScreenPadding.Bottom)
            }
        }
    }
}

/** The same list with no bar of its own, for a tab (the coach app's space details). */
@Composable
fun ReferencedPlayersBrowser(
    clubId: String,
    onOpenPlayer: (playerId: String) -> Unit,
    listBottomPadding: Dp = ScreenPadding.Bottom,
    viewModel: ReferencedPlayersViewModel = koinViewModel(key = "referenced-players-browser-$clubId")
) {
    LaunchedEffect(clubId) { viewModel.load(clubId) }
    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        ReferencedPlayersBody(viewModel, onOpenPlayer, listBottomPadding)
    }
}

@Composable
private fun ReferencedPlayersBody(
    viewModel: ReferencedPlayersViewModel,
    onOpenPlayer: (playerId: String) -> Unit,
    listBottomPadding: Dp
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<FilterDialog?>(null) }

    // Rows stay readable on a landscape phone or a tablet instead of stretching edge to edge.
    Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
        SearchField(filters.query, viewModel::onQueryChange)
        FilterChips(filters, options, onOpen = { dialog = it })
        when (val s = state) {
            ReferencedPlayersUiState.Loading -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = PitchGreen)
            }
            ReferencedPlayersUiState.Error -> ErrorScreen(
                title = stringResource(Res.string.msg_referenced_load_failed),
                onRetry = viewModel::retry,
                modifier = Modifier.fillMaxWidth().height(300.dp)
            )
            is ReferencedPlayersUiState.Idle -> PlayersList(
                state = s,
                filters = filters,
                onLoadMore = viewModel::loadMore,
                onClearFilters = viewModel::clearFilters,
                onOpenPlayer = onOpenPlayer,
                bottomPadding = listBottomPadding
            )
        }
    }

    when (dialog) {
        FilterDialog.OPPONENT -> OpponentDialog(
            opponents = options.opponents,
            selected = filters.opponent,
            onPick = { viewModel.setOpponent(it); dialog = null },
            onDismiss = { dialog = null }
        )
        FilterDialog.POSITION -> PositionDialog(
            positions = options.positions,
            selected = filters.position,
            onPick = { viewModel.setPosition(it); dialog = null },
            onDismiss = { dialog = null }
        )
        FilterDialog.BIRTH_YEAR -> BirthYearDialog(
            years = options.birthYears,
            selected = filters.birthYear,
            onPick = { viewModel.setBirthYear(it); dialog = null },
            onDismiss = { dialog = null }
        )
        FilterDialog.RATING -> RatingDialog(
            choices = options.ratingAbove,
            selected = filters.ratingAbove,
            onPick = { viewModel.setRatingAbove(it); dialog = null },
            onDismiss = { dialog = null }
        )
        null -> Unit
    }
}

private enum class FilterDialog { OPPONENT, POSITION, BIRTH_YEAR, RATING }

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(Res.string.label_search_referenced_players)) },
        leadingIcon = { Icon(painterResource(Res.drawable.ic_search), null, tint = DeepCarbon.copy(alpha = 0.45f)) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.cd_clear_search), tint = DeepCarbon.copy(alpha = 0.55f))
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, disabledContainerColor = Color.White,
            focusedTextColor = DeepCarbon, unfocusedTextColor = DeepCarbon,
            focusedBorderColor = PitchGreen, unfocusedBorderColor = CarbonGray.copy(alpha = 0.3f),
            cursorColor = PitchGreen
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

/** Design: compact pills with a chevron, in a row that scrolls sideways when they don't fit. */
@Composable
private fun FilterChips(filters: ReferencedFilters, options: OpponentPlayerFilterOptions, onOpen: (FilterDialog) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // A filter shows when there is something to pick, or a choice is already set (so it can be cleared).
        if (options.opponents.isNotEmpty() || filters.opponent != null) {
            FilterPill(
                label = filters.opponent?.name ?: stringResource(Res.string.filter_opponent),
                selected = filters.opponent != null,
                onClick = { onOpen(FilterDialog.OPPONENT) }
            )
        }
        if (options.positions.isNotEmpty() || filters.position != null) {
            FilterPill(
                label = filters.position?.let { positionLabel(it) } ?: stringResource(Res.string.filter_position),
                selected = filters.position != null,
                onClick = { onOpen(FilterDialog.POSITION) }
            )
        }
        if (showsBirthYearFilter(options.birthYears, filters.birthYear)) {
            FilterPill(
                label = filters.birthYear?.toString() ?: stringResource(Res.string.filter_birth_year),
                selected = filters.birthYear != null,
                onClick = { onOpen(FilterDialog.BIRTH_YEAR) }
            )
        }
        if (options.ratingAbove.isNotEmpty() || filters.ratingAbove != null) {
            FilterPill(
                label = filters.ratingAbove?.let { "> $it" } ?: stringResource(Res.string.filter_rating),
                selected = filters.ratingAbove != null,
                onClick = { onOpen(FilterDialog.RATING) }
            )
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.height(32.dp)
            .clip(shape)
            .background(if (selected) PitchGreen.copy(alpha = 0.1f) else Color.White, shape)
            .border(1.dp, if (selected) PitchGreen else CarbonGray.copy(alpha = 0.2f), shape)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
            fontWeight = FontWeight.Medium,
            color = if (selected) PitchGreen else DeepCarbon,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(painterResource(Res.drawable.ic_expand_more), null, tint = DeepCarbon.copy(alpha = 0.62f), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun PlayersList(
    state: ReferencedPlayersUiState.Idle,
    filters: ReferencedFilters,
    onLoadMore: () -> Unit,
    onClearFilters: () -> Unit,
    onOpenPlayer: (String) -> Unit,
    bottomPadding: Dp
) {
    val listState = rememberLazyListState()
    val searched = state.searched
    when {
        state.players.isEmpty() && !searched.active && searched.query.isBlank() -> CenteredMessage(
            title = stringResource(Res.string.msg_referenced_empty_title),
            body = stringResource(Res.string.msg_referenced_empty_body)
        )
        state.players.isEmpty() -> CenteredMessage(
            title = stringResource(Res.string.msg_referenced_no_results_title),
            body = stringResource(Res.string.msg_referenced_no_results_body)
        )
        else -> {
            LoadMoreEffect(listState, enabled = state.hasMore && !state.loadingMore, onLoadMore = onLoadMore)
            val groups = remember(state.players) { groupReferencedPlayers(state.players) }
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        pluralStringResource(Res.plurals.referenced_players_count, state.total, state.total),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = SecondaryText,
                        modifier = Modifier.weight(1f)
                    )
                    if (filters.active) {
                        TextButton(onClick = onClearFilters) {
                            Text(stringResource(Res.string.filter_clear), color = LocalClubPalette.current.accent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                // Design: the list sits in one white card with rounded corners.
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = bottomPadding)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .border(1.dp, CarbonGray.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                ) {
                    LazyColumn(Modifier.fillMaxWidth().wrapContentHeight(), state = listState) {
                        groups.forEach { group ->
                            // The club's header only when the list isn't already filtered to one club.
                            if (filters.opponent == null) {
                                item(key = "club-${group.opponentId}") { ClubGroupHeader(group.opponentName, group.players.size) }
                            }
                            items(group.players, key = { it.player.id }) { summary ->
                                PlayerRow(summary, onClick = { onOpenPlayer(summary.player.id) })
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = CarbonGray.copy(alpha = 0.08f))
                            }
                        }
                        if (state.loadingMore) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = PitchGreen, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClubGroupHeader(name: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFFAFAFA)).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF121212),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(count.toString(), style = MaterialTheme.typography.bodySmall, color = SecondaryText)
    }
}

/** One club's players, with the club's name. Clubs and their players are newest sighting first. */
internal data class ReferencedPlayerGroup(
    val opponentId: String,
    val opponentName: String,
    val players: List<OpponentPlayerSummary>
)

/** The year filter shows when there are years to pick, or a year is already picked (so it can be cleared). */
internal fun showsBirthYearFilter(years: List<Int>, selected: Int?): Boolean = years.isNotEmpty() || selected != null

internal fun groupReferencedPlayers(players: List<OpponentPlayerSummary>): List<ReferencedPlayerGroup> {
    // The server pages by shirt number; the newest sighting is ordered here, within the loaded players.
    val newestFirst = players.sortedWith(compareByDescending { it.lastSeen?.dateTime })
    return newestFirst
        .groupBy { it.player.opponentId }
        .map { (opponentId, rows) -> ReferencedPlayerGroup(opponentId, rows.first().opponentName, rows) }
        .sortedWith(compareByDescending { group -> group.players.first().lastSeen?.dateTime })
}

@Composable
private fun PlayerRow(summary: OpponentPlayerSummary, onClick: () -> Unit) {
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

@Composable
private fun CenteredMessage(title: String, body: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = DeepCarbon)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = SecondaryText)
    }
}

@Composable
private fun OpponentDialog(
    opponents: List<OpponentChoice>,
    selected: OpponentChoice?,
    onPick: (OpponentChoice?) -> Unit,
    onDismiss: () -> Unit
) {
    SquadcallDialog(title = stringResource(Res.string.filter_opponent_title), onDismiss = onDismiss, content = {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            ChoiceRow(stringResource(Res.string.filter_any), selected == null) { onPick(null) }
            opponents.forEach { opponent ->
                ChoiceRow(opponent.name, selected?.id == opponent.id) { onPick(opponent) }
            }
        }
    }, buttons = {
        DialogSecondaryButton(stringResource(Res.string.btn_cancel), Modifier.fillMaxWidth(), onClick = onDismiss)
    })
}

@Composable
private fun PositionDialog(
    positions: List<OpponentPlayerPosition>,
    selected: OpponentPlayerPosition?,
    onPick: (OpponentPlayerPosition?) -> Unit,
    onDismiss: () -> Unit
) {
    SquadcallDialog(title = stringResource(Res.string.filter_position_title), onDismiss = onDismiss, content = {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            ChoiceRow(stringResource(Res.string.filter_any), selected == null) { onPick(null) }
            positions.forEach { position ->
                ChoiceRow(positionLabel(position), selected == position) { onPick(position) }
            }
        }
    }, buttons = {
        DialogSecondaryButton(stringResource(Res.string.btn_cancel), Modifier.fillMaxWidth(), onClick = onDismiss)
    })
}

@Composable
private fun BirthYearDialog(
    years: List<Int>,
    selected: Int?,
    onPick: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    SquadcallDialog(title = stringResource(Res.string.filter_birth_year_title), onDismiss = onDismiss, content = {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            ChoiceRow(stringResource(Res.string.filter_any), selected == null) { onPick(null) }
            years.forEach { year ->
                ChoiceRow(year.toString(), selected == year) { onPick(year) }
            }
        }
    }, buttons = {
        DialogSecondaryButton(stringResource(Res.string.btn_cancel), Modifier.fillMaxWidth(), onClick = onDismiss)
    })
}

@Composable
private fun RatingDialog(
    choices: List<Int>,
    selected: Int?,
    onPick: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    SquadcallDialog(title = stringResource(Res.string.filter_rating_title), onDismiss = onDismiss, content = {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            ChoiceRow(stringResource(Res.string.filter_any), selected == null) { onPick(null) }
            choices.forEach { n ->
                ChoiceRow("> $n", selected == n) { onPick(n) }
            }
        }
    }, buttons = {
        DialogSecondaryButton(stringResource(Res.string.btn_cancel), Modifier.fillMaxWidth(), onClick = onDismiss)
    })
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalClubPalette.current.accent
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Not interactive (the row takes the tap), so the colours are set for the disabled state too.
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = accent,
                unselectedColor = CarbonGray.copy(alpha = 0.6f),
                disabledSelectedColor = accent,
                disabledUnselectedColor = CarbonGray.copy(alpha = 0.6f)
            )
        )
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = DeepCarbon)
    }
}
