package com.sportssoftw.squadcall.coach.presentation.ui.space

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.SpaceAgeGroup
import com.sportssoftw.squadcall.model.SpaceDetails
import com.sportssoftw.squadcall.model.SpacePlan
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.ui.components.AdBanner
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.LocalPlans
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryFab
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallMark
import com.sportssoftw.squadcall.presentation.ui.components.displayName
import com.sportssoftw.squadcall.presentation.ui.components.isWide
import com.sportssoftw.squadcall.presentation.ui.components.shortWindow
import com.sportssoftw.squadcall.presentation.ui.components.previewPlans
import com.sportssoftw.squadcall.presentation.ui.opponents.OpponentsBrowser
import com.sportssoftw.squadcall.presentation.ui.referencedplayers.ReferencedPlayersBrowser
import com.sportssoftw.squadcall.presentation.ui.theme.ClubChrome
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.theme.SectionBorderColor
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.coach.generated.resources.Res
import squadcall.app.coach.generated.resources.coach_home_my_space
import squadcall.app.coach.generated.resources.msg_space_details_failed
import squadcall.app.coach.generated.resources.space_details_new_opponent
import squadcall.app.coach.generated.resources.space_details_tab_opponents
import squadcall.app.coach.generated.resources.space_details_tab_players
import squadcall.app.coach.generated.resources.space_details_tab_settings
import squadcall.app.shared.generated.resources.ic_back
import squadcall.app.shared.generated.resources.ic_calendar
import squadcall.app.shared.generated.resources.label_back
import kotlin.time.Instant
import squadcall.app.shared.generated.resources.Res as SharedRes

/**
 * "O meu espaço" (the coach app, the owner's; design "7 · O meu espaço"): the space's crest, name, season and plan,
 * and two tabs. "Adversários": the space's one opponents list, for every age group. "Definições": the space's name and
 * sport (read-only), its Plan card, its age groups ("Escalões deste espaço": open, or ⋮ › Editar), the import from the
 * clubs app, and deleting the space ([SpaceSettings]). On a wide window that isn't short both side by side, with no tabs
 * ([mySpaceSideBySide]); a phone lying down keeps the tabs.
 */
@Composable
fun SpaceDetailsScreen(
    spaceId: String,
    onNavigateBack: () -> Unit,
    onOpenAgeGroup: (ageGroupId: String) -> Unit,
    onEditAgeGroup: (ageGroupId: String) -> Unit,
    onOpenOpponent: (opponentId: String) -> Unit,
    // A referenced player in the Jogadores tab: its details.
    onOpenPlayer: (playerId: String) -> Unit,
    onCreateOpponent: (name: String) -> Unit,
    onSeePlans: () -> Unit,
    onSpaceDeleted: () -> Unit,
    // Set when a screen opened from here changed something: reload.
    refresh: Boolean = false,
    onRefreshed: () -> Unit = {},
    viewModel: SpaceDetailsViewModel = koinViewModel(),
    // Definições' plan card (this season's age groups, as `/spaces` counts them) and deleting the space.
    settingsViewModel: MySpaceViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val settings by settingsViewModel.state.collectAsStateWithLifecycle()
    val settingsRefreshing by settingsViewModel.isRefreshing.collectAsStateWithLifecycle()
    val deleteDialog by settingsViewModel.deleteDialog.collectAsStateWithLifecycle()
    LaunchedEffect(spaceId) {
        viewModel.load(spaceId)
        settingsViewModel.open(spaceId)
    }
    LaunchedEffect(settingsViewModel) { settingsViewModel.spaceDeleted.collect { onSpaceDeleted() } }
    // Copying an age group from the clubs app (TECHNICAL_DECISIONS §81): offered to the owner when it's available.
    val import = rememberAgeGroupImport()
    val snackbar = remember { SnackbarHostState() }
    AgeGroupImportMessages(import, snackbar)
    LaunchedEffect(refresh) {
        if (refresh) {
            onRefreshed()
            viewModel.load(spaceId, force = true)
            settingsViewModel.reloadKeepingContent()
        }
    }
    val details = (state as? SpaceDetailsUiState.Loaded)?.details
    SpaceDetailsContent(
        state = state,
        spaceId = spaceId,
        onNavigateBack = onNavigateBack,
        onRetry = { viewModel.load(spaceId, force = true) },
        opponents = {
            OpponentsBrowser(
                spaceId, onOpponentClick = { onOpenOpponent(it.id) }, onCreateOpponent = onCreateOpponent, refresh = refresh,
                // Room under the last row for "Novo adversário", which floats over the list.
                listBottomPadding = 88.dp
            )
        },
        players = {
            ReferencedPlayersBrowser(
                spaceId, onOpenPlayer = onOpenPlayer,
                // Room under the last row, as the opponents list has.
                listBottomPadding = 88.dp
            )
        },
        onCreateOpponent = { onCreateOpponent("") },
        settings = { modifier ->
            // Pull down to read the space again (the server, not the cache: TECHNICAL_DECISIONS §83).
            PullToRefreshBox(
                isRefreshing = isRefreshing || settingsRefreshing,
                onRefresh = {
                    viewModel.refreshContent()
                    settingsViewModel.refreshContent()
                },
                modifier = Modifier.fillMaxSize()
            ) {
                SettingsPane(
                    settings,
                    ageGroups = (state as? SpaceDetailsUiState.Loaded)?.ageGroups.orEmpty(),
                    modifier = modifier,
                    onRetry = settingsViewModel::load,
                    onSeePlans = onSeePlans,
                    onDeleteSpace = settingsViewModel::onDeleteSpaceOpened,
                    onOpenAgeGroup = onOpenAgeGroup,
                    onEditAgeGroup = onEditAgeGroup,
                    onImport = if (import.available && details?.isOwner == true) ({ import.start(spaceId) }) else null
                )
            }
        },
        snackbar = snackbar
    )
    DeleteSpaceDialogs(
        settings,
        deleteDialog,
        onPasswordChanged = settingsViewModel::onDeletePasswordChanged,
        onConfirm = settingsViewModel::onDeleteSpaceConfirmed,
        onDismiss = settingsViewModel::onDeleteSpaceDismissed
    )
    AgeGroupImportDialogs(
        import,
        spaceId = spaceId,
        sport = details?.space?.sport ?: SportType.FOOTBALL,
        plan = details?.plan,
        onImported = {
            viewModel.load(spaceId, force = true)
            settingsViewModel.reloadKeepingContent()
        }
    )
}

@Composable
private fun SpaceDetailsContent(
    state: SpaceDetailsUiState,
    spaceId: String,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit,
    opponents: @Composable () -> Unit,
    // The referenced players (Adversários › Jogadores), a tab between the opponents and the settings.
    players: @Composable () -> Unit,
    onCreateOpponent: () -> Unit,
    // Definições, given its pane's modifier.
    settings: @Composable (Modifier) -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    initialTab: Int = OPPONENTS_TAB
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val loaded = state as? SpaceDetailsUiState.Loaded
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A wide window that isn't short: the opponents and the settings side by side, no tabs. A phone lying down
        // keeps the tabs, or the opponents' floating button would sit over Definições.
        val sideBySide = mySpaceSideBySide(wide = isWide, short = shortWindow())
        val newOpponent: @Composable () -> Unit = {
            PrimaryFab(stringResource(Res.string.space_details_new_opponent), onClick = onCreateOpponent)
        }
        Scaffold(
            contentWindowInsets = ScreenWindowInsets,
            containerColor = ScreenBackground,
            topBar = { SpaceHeader(loaded?.details, tab = tab.takeUnless { sideBySide }, onSelectTab = { tab = it }, onNavigateBack = onNavigateBack) },
            bottomBar = { AdBanner(spaceId = spaceId, alone = true) },
            snackbarHost = { SnackbarHost(snackbar) },
            floatingActionButton = {
                // Side by side, the button floats in the opponents' pane instead.
                if (loaded != null && !sideBySide && tab == OPPONENTS_TAB) newOpponent()
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    state == SpaceDetailsUiState.Failed -> ErrorScreen(title = stringResource(Res.string.msg_space_details_failed), body = null, onRetry = onRetry, modifier = Modifier.fillMaxSize())
                    loaded == null -> Unit
                    sideBySide -> Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            opponents()
                            Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) { newOpponent() }
                        }
                        VerticalDivider(color = SectionBorderColor)
                        Box(Modifier.weight(1f).fillMaxHeight()) { settings(Modifier) }
                    }
                    tab == OPPONENTS_TAB -> opponents()
                    tab == PLAYERS_TAB -> players()
                    else -> settings(Modifier)
                }
            }
        }
    }
}

/**
 * Adversários and Definições side by side (no tabs) on a [wide] window that isn't [short]; a phone lying down is
 * wide but short, and keeps the tabs.
 */
internal fun mySpaceSideBySide(wide: Boolean, short: Boolean): Boolean = wide && !short

private const val OPPONENTS_TAB = 0
private const val PLAYERS_TAB = 1
private const val SETTINGS_TAB = 2

/**
 * Definições, from [state] (the space and its plan, `/spaces`) and [ageGroups] (the space's details): a spinner until
 * the space is in, its error with Retry, then [SpaceSettings] with "Escalões deste espaço" in it.
 */
@Composable
private fun SettingsPane(
    state: MySpaceUiState,
    ageGroups: List<SpaceAgeGroup>,
    onRetry: () -> Unit,
    onSeePlans: () -> Unit,
    onDeleteSpace: () -> Unit,
    onOpenAgeGroup: (String) -> Unit,
    onEditAgeGroup: (String) -> Unit,
    onImport: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    when (state) {
        MySpaceUiState.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PitchGreen) }
        MySpaceUiState.Failed -> ErrorScreen(title = stringResource(Res.string.msg_space_details_failed), body = null, onRetry = onRetry, modifier = modifier.fillMaxSize())
        is MySpaceUiState.Loaded -> SpaceSettings(state, onSeePlans = onSeePlans, onDeleteSpace = onDeleteSpace, modifier = modifier) {
            SpaceSettingsAgeGroups(ageGroups, onOpenAgeGroup, onEditAgeGroup, onSeePlans, onImport)
        }
    }
}

/** The bar: back and "O meu espaço", the space's crest, name, season and plan, then the tabs unless [tab] is null (wide). */
@Composable
private fun SpaceHeader(
    details: SpaceDetails?,
    tab: Int?,
    onSelectTab: (Int) -> Unit,
    onNavigateBack: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().background(ClubChrome)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onNavigateBack) {
                Icon(painterResource(SharedRes.drawable.ic_back), stringResource(SharedRes.string.label_back), tint = Color.White)
            }
            Text(
                stringResource(Res.string.coach_home_my_space),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White
            )
        }
        if (details != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpaceCrest(details.space, size = 52.dp)
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        details.space.name,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        details.seasonName?.let { SeasonChip(it) }
                        if (details.isOwner) Badge(details.plan.displayName(), PitchGreen)
                    }
                }
            }
        }
        if (tab != null) {
            PrimaryTabRow(
                selectedTabIndex = tab,
                containerColor = ClubChrome,
                contentColor = Color.White,
                indicator = { TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(tab), width = 64.dp, color = PitchGreen) },
                divider = {}
            ) {
                listOf(
                    OPPONENTS_TAB to Res.string.space_details_tab_opponents,
                    PLAYERS_TAB to Res.string.space_details_tab_players,
                    SETTINGS_TAB to Res.string.space_details_tab_settings
                ).forEach { (index, label) ->
                    Tab(
                        selected = tab == index,
                        onClick = { onSelectTab(index) },
                        selectedContentColor = Color.White,
                        unselectedContentColor = Color.White.copy(alpha = 0.6f),
                        text = { Text(stringResource(label), fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Normal) }
                    )
                }
            }
        }
    }
}

/** The space's image, or the Squadcall mark on green until it has one. */
@Composable
fun SpaceCrest(space: Club, size: Dp) {
    if (space.logoUrl != null) {
        SpaceLogo(space, size)
    } else {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).background(PitchGreen),
            contentAlignment = Alignment.Center
        ) {
            SquadcallMark(size = size * 0.8f, lightDotColor = Color.White, darkDotColor = Color.White.copy(alpha = 0.85f), onTile = false)
        }
    }
}

@Composable
private fun SeasonChip(name: String) {
    Row(
        Modifier.border(BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(painterResource(SharedRes.drawable.ic_calendar), contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        Text(name, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
    }
}

@Composable
private fun Badge(text: String, background: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(background).padding(horizontal = 10.dp, vertical = 2.dp)
    )
}

private val previewSpace = Club(id = "space-1", name = "Espaço de Ana Silva", status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL)

private fun previewAgeGroup(id: String, name: String, year: Int) = SpaceAgeGroup(
    AgeGroup(id = id, clubId = "space-1", name = name, seasonId = "s1", startYear = year, endYear = year, teamSize = 7),
    teams = listOf("A")
)

private val previewDetails = SpaceDetails(
    space = previewSpace, isOwner = true, plan = SpacePlan("PRO"), seasonName = "26/27",
    ageGroups = listOf(
        previewAgeGroup("1", "CF Santa Iria - Sub 9", 2018),
        previewAgeGroup("2", "Povoense - Sub 12", 2015),
        previewAgeGroup("3", "Povoense - Sub 13", 2014)
    )
)

@Composable
private fun SpaceDetailsPreviewContent(initialTab: Int = OPPONENTS_TAB) {
    SquadcallTheme {
        CompositionLocalProvider(LocalPlans provides previewPlans) {
            val loaded = SpaceDetailsUiState.Loaded(previewDetails)
            SpaceDetailsContent(
                loaded, "space-1", onNavigateBack = {}, onRetry = {}, opponents = {}, players = {}, onCreateOpponent = {},
                initialTab = initialTab,
                settings = { modifier ->
                    SettingsPane(
                        MySpaceUiState.Loaded(previewSpace, SpacePlan("PRO"), ageGroupsThisSeason = 3, ageGroupCount = 3),
                        loaded.ageGroups, onRetry = {}, onSeePlans = {}, onDeleteSpace = {}, onOpenAgeGroup = {}, onEditAgeGroup = {}, onImport = {}, modifier = modifier
                    )
                }
            )
        }
    }
}

@Preview
@Composable
private fun SpaceDetailsPreview() {
    SpaceDetailsPreviewContent()
}

@Preview
@Composable
private fun SpaceDetailsSettingsPreview() {
    SpaceDetailsPreviewContent(initialTab = SETTINGS_TAB)
}

// A tablet or an unfolded foldable: side by side, the button in the opponents' pane.
@Preview(widthDp = 900, heightDp = 700)
@Composable
private fun SpaceDetailsWidePreview() {
    SpaceDetailsPreviewContent()
}

// A phone lying down (wide but short): the tabs stay.
@Preview(widthDp = 800, heightDp = 360)
@Composable
private fun SpaceDetailsLandscapePreview() {
    SpaceDetailsPreviewContent()
}

@Preview
@Composable
private fun SpaceDetailsFailedPreview() {
    SquadcallTheme {
        SpaceDetailsContent(SpaceDetailsUiState.Failed, "space-1", onNavigateBack = {}, onRetry = {}, opponents = {}, players = {}, onCreateOpponent = {}, settings = {})
    }
}
