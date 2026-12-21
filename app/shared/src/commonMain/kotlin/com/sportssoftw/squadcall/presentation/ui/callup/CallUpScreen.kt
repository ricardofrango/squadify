package com.sportssoftw.squadcall.presentation.ui.callup

import com.sportssoftw.squadcall.presentation.ui.components.AdOverBar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.PlayerPosition
import com.sportssoftw.squadcall.presentation.navigation.collectSettledState
import com.sportssoftw.squadcall.presentation.ui.components.CalendarIcon
import com.sportssoftw.squadcall.presentation.ui.components.ConfirmDialog
import com.sportssoftw.squadcall.presentation.ui.components.DateRangeSheet
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.FilterSheetChip
import com.sportssoftw.squadcall.presentation.ui.components.OptionsSheet
import com.sportssoftw.squadcall.presentation.ui.components.PlayerBadge
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryLoadingButton
import com.sportssoftw.squadcall.presentation.ui.components.RatingPill
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.StatsSecondaryText
import com.sportssoftw.squadcall.presentation.ui.components.isWide
import com.sportssoftw.squadcall.presentation.ui.components.labelRes
import com.sportssoftw.squadcall.presentation.ui.components.shortLabelRes
import com.sportssoftw.squadcall.presentation.ui.components.safeBottomPadding
import com.sportssoftw.squadcall.presentation.ui.components.shortDateLabel
import com.sportssoftw.squadcall.presentation.ui.components.twoDecimals
import com.sportssoftw.squadcall.presentation.ui.components.weekdayDateLabel
import com.sportssoftw.squadcall.presentation.ui.fullstats.previewFullStats
import com.sportssoftw.squadcall.presentation.ui.livematch.previewLiveDetails
import com.sportssoftw.squadcall.presentation.ui.theme.AlertRed
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.shared.generated.resources.*
import kotlin.time.Instant

/**
 * The call-up screen (design "CallUpScreen"): every player who can be called up in one table, the
 * saved call-up ticked, with each one's final ranking over a period to help pick. The chips choose the
 * period (only with rankings) and filter by position; the footer counts the ticked players and closes
 * the call-up. Back with changes asks before throwing them away; [onClosed] once it's saved.
 */
@Composable
fun CallUpScreen(
    matchId: String,
    onNavigateBack: () -> Unit,
    onClosed: () -> Unit,
    viewModel: CallUpViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val state = viewModel.state.collectSettledState()
        LaunchedEffect(matchId) { viewModel.load(matchId) }
        LaunchedEffect(viewModel) { viewModel.closed.collect { onClosed() } }
        CallUpContent(
            state = state,
            onNavigateBack = onNavigateBack,
            onRetry = { viewModel.load(matchId) },
            onToggle = viewModel::onToggle,
            onColumnTapped = viewModel::onColumnTapped,
            onPosition = viewModel::onPosition,
            onPeriod = viewModel::onPeriod,
            onCustomRange = viewModel::onCustomRange,
            onClose = viewModel::onClose,
            onConfirmClose = viewModel::onConfirmClose,
            onDismissConfirm = viewModel::onDismissConfirm
        )
    }
}

internal enum class CallUpSheet { NONE, PERIOD, CUSTOM, POSITION }

@Composable
private fun CallUpContent(
    state: CallUpUiState,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit,
    onToggle: (String) -> Unit,
    onColumnTapped: (CallUpColumn) -> Unit,
    onPosition: (PlayerPosition?) -> Unit,
    onPeriod: (CallUpPeriod) -> Unit,
    onCustomRange: (LocalDate, LocalDate) -> Unit,
    onClose: () -> Unit,
    onConfirmClose: () -> Unit,
    onDismissConfirm: () -> Unit,
    initialSheet: CallUpSheet = CallUpSheet.NONE
) {
    val ready = state as? CallUpUiState.Ready
    var sheet by rememberSaveable { mutableStateOf(initialSheet) }
    // Leaving with ticks that weren't saved asks first (the top bar's back and the system's).
    val hasChanges = ready?.hasChanges == true
    var showDiscard by remember { mutableStateOf(false) }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = hasChanges,
        onBackCompleted = { showDiscard = true }
    )
    Scaffold(
        contentWindowInsets = ScreenWindowInsets,
        containerColor = ScreenBackground,
        topBar = {
            SquadcallTopBar(
                title = stringResource(Res.string.cu_title),
                subtitle = ready?.let { gameLabel(it) },
                onNavigateBack = { if (hasChanges) showDiscard = true else onNavigateBack() }
            )
        },
        // The ad above the footer.
        bottomBar = { AdOverBar(if (ready != null) ({ Footer(ready, onClose) }) else null) }
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding)
        when (state) {
            CallUpUiState.Loading -> Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PitchGreen) }
            is CallUpUiState.Error -> ErrorScreen(title = state.message, body = null, onRetry = onRetry, modifier = modifier)
            is CallUpUiState.Ready -> BoxWithConstraints(modifier) {
                val wide = isWide
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = WideMaxWidth).fillMaxWidth()) {
                        Filters(state, onOpen = { sheet = it })
                        CallUpTable(state, wide, onToggle, onColumnTapped, Modifier.weight(1f, fill = false))
                    }
                }
            }
        }
    }

    if (ready != null) {
        val close = { sheet = CallUpSheet.NONE }
        when (sheet) {
            CallUpSheet.PERIOD -> OptionsSheet(
                title = stringResource(Res.string.cu_period),
                subtitle = stringResource(Res.string.cu_period_hint),
                options = CallUpPeriod.entries,
                selected = ready.period,
                label = { stringResource(it.labelRes()) },
                sublabel = { periodRangeLabel(ready, it) },
                onSelected = { period ->
                    if (period == CallUpPeriod.CUSTOM) sheet = CallUpSheet.CUSTOM else {
                        onPeriod(period)
                        close()
                    }
                },
                onDismiss = close
            )
            CallUpSheet.CUSTOM -> ready.stats?.let { stats ->
                DateRangeSheet(
                    seasonStart = stats.seasonStart,
                    seasonEnd = stats.seasonEnd,
                    today = ready.today,
                    from = ready.customFrom,
                    to = ready.customTo,
                    onApply = { from, to ->
                        onCustomRange(from, to)
                        close()
                    },
                    onDismiss = close
                )
            }
            CallUpSheet.POSITION -> OptionsSheet(
                title = stringResource(Res.string.fs_col_position),
                options = listOf<PlayerPosition?>(null) + PlayerPosition.entries,
                selected = ready.position,
                label = { positionLabel(it) },
                onSelected = {
                    onPosition(it)
                    close()
                },
                onDismiss = close
            )
            CallUpSheet.NONE -> Unit
        }

        ready.confirmLeaving?.let { leaving ->
            val body = if (leaving.size == 1) {
                val starter = ready.candidates.firstOrNull { it.id == leaving.single() }
                stringResource(Res.string.cu_starter_leaving_one, starter?.let { "${it.firstName} ${it.lastName}" }.orEmpty())
            } else {
                stringResource(Res.string.cu_starter_leaving_many, leaving.size)
            }
            ConfirmDialog(
                title = stringResource(Res.string.cu_close_title),
                body = body,
                onConfirm = onConfirmClose,
                onDismiss = onDismissConfirm,
                confirmLabel = stringResource(Res.string.cu_close),
                dismissLabel = stringResource(Res.string.label_back),
                destructive = false
            )
        }
    }

    if (showDiscard) {
        ConfirmDialog(
            title = stringResource(Res.string.club_discard_title),
            body = stringResource(Res.string.msg_callup_discard),
            onConfirm = { showDiscard = false; onNavigateBack() },
            onDismiss = { showDiscard = false },
            confirmLabel = stringResource(Res.string.club_discard_confirm),
            dismissLabel = stringResource(Res.string.btn_keep_editing)
        )
    }
}

/** "Sáb 14 nov · vs Benfica": the game the call-up is for. */
@Composable
private fun gameLabel(state: CallUpUiState.Ready): String {
    val date = state.details.match.dateTime.toLocalDateTime(TimeZone.currentSystemDefault()).date
    val opponent = state.details.opponent.let { it.shortName ?: it.name }
    return "${weekdayDateLabel(date)} · vs $opponent"
}

// ---- Filters ----

/**
 * The period (white, only with rankings) and the position (dark while it filters), each opening its
 * sheet. One row that scrolls sideways.
 */
@Composable
private fun Filters(state: CallUpUiState.Ready, onOpen: (CallUpSheet) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (state.showRankings) {
            FilterSheetChip(periodChipLabel(state), { onOpen(CallUpSheet.PERIOD) }, active = false, icon = { CalendarIcon(it) })
        }
        FilterSheetChip(positionLabel(state.position), { onOpen(CallUpSheet.POSITION) }, active = state.position != null)
    }
}

private fun CallUpPeriod.labelRes(): StringResource = when (this) {
    CallUpPeriod.LAST_7_DAYS -> Res.string.cu_last_7_days
    CallUpPeriod.LAST_MONTH -> Res.string.cu_last_month
    CallUpPeriod.SEASON -> Res.string.cu_this_season
    CallUpPeriod.CUSTOM -> Res.string.cu_custom
}

/** The period's name; a custom one by its dates ("2 nov – Hoje"), which say more. */
@Composable
private fun periodChipLabel(state: CallUpUiState.Ready): String =
    if (state.period == CallUpPeriod.CUSTOM) periodRangeLabel(state, CallUpPeriod.CUSTOM) ?: stringResource(Res.string.cu_custom)
    else stringResource(state.period.labelRes())

/**
 * The days [period] covers, "28 nov – Hoje": the season from its first day. A custom period not picked
 * yet has none.
 */
@Composable
private fun periodRangeLabel(state: CallUpUiState.Ready, period: CallUpPeriod): String? {
    val (from, to) = period.range(state.today, state.customFrom, state.customTo)
    val start = from ?: state.stats?.seasonStart?.takeIf { period == CallUpPeriod.SEASON } ?: return null
    val end = if (to == null || to == state.today) stringResource(Res.string.fs_today) else shortDateLabel(to)
    return stringResource(Res.string.fs_range, shortDateLabel(start), end)
}

@Composable
private fun positionLabel(position: PlayerPosition?): String =
    position?.let { stringResource(it.labelRes()) } ?: stringResource(Res.string.fs_position_all)

// ---- Table ----

private val WideMaxWidth = 808.dp
// The tick box column: 15dp before the box, and half that after it, so the name gets the room.
private val CheckBoxSize = 22.dp
private val CheckColumnPadding = PaddingValues(start = 15.dp, end = 7.5.dp)
private val HeaderHeight = 44.dp
private val RowMinHeight = 56.dp
private val TableBorder = Color(0xFFE0E0E0)
private val RowDivider = Color(0xFFEEEEEE)
private val UncheckedBox = Color(0xFF8A8A8A)
private val HeaderText = Color(0xFF424242)
private val SecondaryCellText = Color(0xFF4A4A4A)
private val TableShape = RoundedCornerShape(16.dp)

// On a phone the position is one letter (GR / GK for the goalkeeper), so the name gets the room.
private fun positionColumnWidth(wide: Boolean): Dp = if (wide) 160.dp else 52.dp
private fun rankingColumnWidth(wide: Boolean): Dp = if (wide) 120.dp else 78.dp

/**
 * The header (✓ · Jogador · Posição · Ranking, the sorted one with its arrow) and a row per player.
 * Edge to edge on a phone; from a medium width a bordered, rounded card. As tall as its rows, up to
 * the space left, past which they scroll.
 */
@Composable
private fun CallUpTable(
    state: CallUpUiState.Ready,
    wide: Boolean,
    onToggle: (String) -> Unit,
    onColumnTapped: (CallUpColumn) -> Unit,
    modifier: Modifier
) {
    val frame = if (wide) Modifier.clip(TableShape).background(Color.White).border(1.dp, TableBorder, TableShape)
    else Modifier.background(Color.White).topAndBottomBorder()
    Column(modifier.fillMaxWidth().then(frame)) {
        Row(Modifier.fillMaxWidth().height(HeaderHeight), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(CheckColumnPadding).width(CheckBoxSize), contentAlignment = Alignment.Center) {
                Icon(painterResource(Res.drawable.ic_check), contentDescription = null, tint = Color(0xFF757575), modifier = Modifier.size(16.dp))
            }
            HeaderCell(stringResource(Res.string.cu_player), CallUpColumn.NAME, state.order, onColumnTapped, Modifier.weight(1f))
            HeaderCell(stringResource(if (wide) Res.string.fs_col_position else Res.string.cu_col_position_short), CallUpColumn.POSITION, state.order, onColumnTapped, Modifier.width(positionColumnWidth(wide)), centred = true)
            if (state.showRankings) {
                HeaderCell(
                    stringResource(Res.string.cu_ranking), CallUpColumn.RANKING, state.order, onColumnTapped,
                    Modifier.width(rankingColumnWidth(wide)), centred = true
                )
            }
        }
        HorizontalDivider(color = TableBorder)
        LazyColumn {
            items(state.rows, key = { it.player.id }) { row ->
                PlayerRow(
                    row = row,
                    checked = row.player.id in state.selectedIds,
                    showRanking = state.showRankings,
                    wide = wide,
                    enabled = !state.isSaving,
                    onToggle = { onToggle(row.player.id) }
                )
            }
        }
    }
}

@Composable
private fun HeaderCell(name: String, column: CallUpColumn, order: CallUpOrder, onTapped: (CallUpColumn) -> Unit, modifier: Modifier, centred: Boolean = false) {
    val sorted = order.column == column
    val arrow = if (!sorted) "" else if (order.descending) " ↓" else " ↑"
    Box(
        modifier.fillMaxHeight().semantics { role = Role.Button }.clickable { onTapped(column) },
        contentAlignment = if (centred) Alignment.Center else Alignment.CenterStart
    ) {
        Text(
            name + arrow,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
            color = if (sorted) DeepCarbon else HeaderText,
            maxLines = 1
        )
    }
}

/**
 * A player: tapped to tick or untick, staying where it is. A ticked row is tinted, with a green box.
 * A player in the saved starting team carries a tag, so it's clear unticking them changes the team.
 */
@Composable
private fun PlayerRow(row: CallUpTableRow, checked: Boolean, showRanking: Boolean, wide: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val player = row.player
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = RowMinHeight)
            // A ticked row is tinted with the accent (the club's colour inside a club).
            .background(if (checked) PitchGreen.copy(alpha = 0.07f).compositeOver(Color.White) else Color.White)
            .bottomDivider()
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.padding(CheckColumnPadding).width(CheckBoxSize), contentAlignment = Alignment.Center) {
            val boxShape = RoundedCornerShape(6.dp)
            Box(
                Modifier.size(CheckBoxSize).background(if (checked) PitchGreen else Color.White, boxShape).border(2.dp, if (checked) PitchGreen else UncheckedBox, boxShape),
                contentAlignment = Alignment.Center
            ) {
                if (checked) Icon(painterResource(Res.drawable.ic_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
        Row(Modifier.weight(1f).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            PlayerBadge(player.photoUrl, player.shirtNumber, photoSize = 30.dp)
            Spacer(Modifier.width(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "${player.firstName} ${player.lastName}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    color = DeepCarbon,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (row.starter) StarterTag()
            }
        }
        Text(
            player.position?.let { stringResource(if (wide) it.labelRes() else it.shortLabelRes()) } ?: "—",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = if (player.position == null) StatsSecondaryText else SecondaryCellText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(positionColumnWidth(wide))
        )
        if (showRanking) {
            Box(Modifier.width(rankingColumnWidth(wide)), contentAlignment = Alignment.Center) {
                val ranking = row.ranking
                if (ranking == null) {
                    Box(
                        Modifier.widthIn(min = 48.dp).height(24.dp).border(1.dp, CarbonGray.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("—", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = StatsSecondaryText)
                    }
                } else {
                    RatingPill(ranking, ranking.twoDecimals(), minWidth = 48.dp, height = 24.dp, fontSize = 12.sp, corner = 12.dp)
                }
            }
        }
    }
}

@Composable
private fun StarterTag() {
    Box(Modifier.height(18.dp).background(PitchGreen.copy(alpha = 0.12f), RoundedCornerShape(9.dp)).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(Res.string.cu_starter_tag), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp), color = PitchGreen, maxLines = 1)
    }
}

// Over the rows, whose own colour would hide it.
private fun Modifier.topAndBottomBorder() = drawWithContent {
    drawContent()
    drawLine(TableBorder, Offset(0f, 0.5f), Offset(size.width, 0.5f), strokeWidth = 1f)
    drawLine(TableBorder, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), strokeWidth = 1f)
}

private fun Modifier.bottomDivider() = drawBehind {
    drawLine(RowDivider, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), strokeWidth = 1f)
}

// ---- Footer ----

/**
 * Pinned under the table: "{n} convocados · mínimo {m}" (the count red below the minimum) and the close
 * button, disabled below the minimum or while saving; a failed save's message above them. From a
 * medium width the count and the button share a row, as wide as the table.
 */
@Composable
private fun Footer(state: CallUpUiState.Ready, onClose: () -> Unit) {
    Surface(color = Color.White, shadowElevation = 8.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().safeBottomPadding(), contentAlignment = Alignment.TopCenter) {
            val wide = isWide
            Column(
                Modifier.widthIn(max = WideMaxWidth).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                val button = @Composable { m: Modifier ->
                    PrimaryLoadingButton(
                        text = Res.string.cu_close,
                        submittingText = Res.string.cu_close,
                        isLoading = state.isSaving,
                        enabled = state.canClose,
                        onClick = onClose,
                        modifier = m
                    )
                }
                if (wide) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CountText(state, Modifier.weight(1f))
                        button(Modifier.width(380.dp))
                    }
                } else {
                    CountText(state, Modifier.fillMaxWidth())
                    button(Modifier)
                }
            }
        }
    }
}

/** The count in bold (red below the minimum), then the minimum. */
@Composable
private fun CountText(state: CallUpUiState.Ready, modifier: Modifier) {
    val minimum = state.details.match.teamSize
    val text = stringResource(Res.string.cu_count, state.count, minimum)
    // "{n} convocados" is the part before the separator, in both languages.
    val countEnd = text.indexOf(" · ").takeIf { it >= 0 } ?: text.length
    val countColor = if (state.count < minimum) AlertRed else DeepCarbon
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = countColor)) { append(text.substring(0, countEnd)) }
            append(text.substring(countEnd))
        },
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
        color = SecondaryCellText,
        modifier = modifier
    )
}

// ---- Previews ----

private fun previewReady(ticked: Int = 7, rankings: Boolean = true, confirm: Boolean = false): CallUpUiState.Ready {
    val match = Match(id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.parse("2026-11-14T10:00:00Z"), status = MatchStatus.SCHEDULED)
    // p1..p9 called up, p1..p4 placed on the pitch.
    val details = previewLiveDetails(match, placed = 4)
    val stats = previewFullStats(canSeeRatings = rankings)
    return CallUpUiState.Ready(
        details = details,
        stats = stats,
        period = CallUpPeriod.SEASON,
        customFrom = null,
        customTo = null,
        position = null,
        order = defaultCallUpOrder(rankings),
        selectedIds = details.callUps.take(ticked).map { it.player.id }.toSet(),
        isSaving = false,
        error = null,
        confirmLeaving = if (confirm) setOf("p1") else null,
        today = LocalDate(2026, 11, 10)
    )
}

@Composable
private fun PreviewCallUp(state: CallUpUiState, sheet: CallUpSheet = CallUpSheet.NONE) {
    SquadcallTheme {
        CallUpContent(state, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, initialSheet = sheet)
    }
}

@Preview
@Composable
private fun CallUpPreview() = PreviewCallUp(previewReady())

@Preview
@Composable
private fun CallUpBelowMinimumPreview() = PreviewCallUp(previewReady(ticked = 5))

@Preview
@Composable
private fun CallUpNoRankingsPreview() = PreviewCallUp(previewReady(rankings = false))

@Preview(widthDp = 840, heightDp = 900)
@Composable
private fun CallUpWidePreview() = PreviewCallUp(previewReady())

@Preview
@Composable
private fun CallUpConfirmPreview() = PreviewCallUp(previewReady(confirm = true))

@Preview
@Composable
private fun CallUpPeriodSheetPreview() = PreviewCallUp(previewReady(), CallUpSheet.PERIOD)
