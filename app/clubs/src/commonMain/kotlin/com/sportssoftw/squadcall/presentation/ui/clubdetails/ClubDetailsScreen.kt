package com.sportssoftw.squadcall.presentation.ui.clubdetails

import com.sportssoftw.squadcall.domain.config.FeatureFlagsStore
import org.koin.compose.koinInject
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.besideRail
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.OpenItemsCountBadge
import com.sportssoftw.squadcall.presentation.ui.components.openItemsFor
import com.sportssoftw.squadcall.presentation.ui.components.ClubCrest
import com.sportssoftw.squadcall.presentation.ui.components.SectionShape
import com.sportssoftw.squadcall.presentation.ui.components.TeamSummaryCard
import com.sportssoftw.squadcall.presentation.ui.components.bornLine
import com.sportssoftw.squadcall.presentation.ui.components.kickoffLabel
import com.sportssoftw.squadcall.presentation.ui.components.nextGameLine
import com.sportssoftw.squadcall.presentation.ui.components.teamsLine
import com.sportssoftw.squadcall.model.ClubHome
import com.sportssoftw.squadcall.model.ClubHomeNextUp
import com.sportssoftw.squadcall.model.TeamFormEntry
import com.sportssoftw.squadcall.model.result
import com.sportssoftw.squadcall.presentation.ui.theme.DeepGreen
import org.jetbrains.compose.resources.painterResource
import squadcall.app.shared.generated.resources.ic_chevron_right
import squadcall.app.shared.generated.resources.import_dialog_import_failed
import squadcall.app.shared.generated.resources.import_still_running
import squadcall.app.shared.generated.resources.msg_refresh_failed
import squadcall.app.shared.generated.resources.club_details_import_age_groups
import com.sportssoftw.squadcall.presentation.agegroupimport.AgeGroupHandoff
import com.sportssoftw.squadcall.presentation.agegroupimport.AgeGroupImportDialog
import com.sportssoftw.squadcall.presentation.agegroupimport.COACH_APP_PACKAGES
import com.sportssoftw.squadcall.presentation.agegroupimport.rememberAgeGroupHandoff
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.sportssoftw.squadcall.presentation.ui.components.useNavigationRail
import com.sportssoftw.squadcall.presentation.ui.components.SectionBorder
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import kotlin.time.Instant
import com.sportssoftw.squadcall.domain.usecase.ClubDetails
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.SeasonType
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.presentation.ui.theme.FilterRowPadding
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import androidx.compose.ui.tooling.preview.Preview
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import squadcall.app.shared.generated.resources.ic_close
import squadcall.app.shared.generated.resources.cd_disable_player
import squadcall.app.shared.generated.resources.btn_reactivate
import squadcall.app.shared.generated.resources.label_player_disabled
import kotlinx.datetime.LocalDate
import com.sportssoftw.squadcall.model.TrainingPlanLevel
import com.sportssoftw.squadcall.presentation.navigation.collectSettledState
import org.jetbrains.compose.resources.StringResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import com.sportssoftw.squadcall.presentation.ui.components.DetailBottomBar
import com.sportssoftw.squadcall.presentation.ui.components.DetailRail
import com.sportssoftw.squadcall.presentation.ui.components.DetailTab
import com.sportssoftw.squadcall.presentation.ui.components.readableListPadding
import com.sportssoftw.squadcall.presentation.ui.components.readableWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.presentation.ui.components.LoadMoreEffect
import com.sportssoftw.squadcall.presentation.ui.components.loadingMoreItem
import androidx.compose.foundation.lazy.rememberLazyListState
import com.sportssoftw.squadcall.presentation.ui.components.EmptyStateCallToAction
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import com.sportssoftw.squadcall.presentation.ui.components.labelRes
import com.sportssoftw.squadcall.presentation.ui.components.PlayerBadge
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.more_add_players
import squadcall.app.shared.generated.resources.more_create_team
import squadcall.app.shared.generated.resources.btn_retry
import squadcall.app.shared.generated.resources.ic_account
import squadcall.app.shared.generated.resources.ic_age_group
import squadcall.app.shared.generated.resources.ic_calendar
import squadcall.app.shared.generated.resources.ic_home
import squadcall.app.shared.generated.resources.ic_more
import squadcall.app.shared.generated.resources.ic_player
import squadcall.app.shared.generated.resources.ic_teams
import squadcall.app.shared.generated.resources.label_add_players_to_age_group
import squadcall.app.shared.generated.resources.label_add_players_to_club
import squadcall.app.shared.generated.resources.label_add_season
import squadcall.app.shared.generated.resources.label_all_ages
import squadcall.app.shared.generated.resources.label_all_seasons
import squadcall.app.shared.generated.resources.label_create_age_group
import squadcall.app.shared.generated.resources.label_create_staff
import squadcall.app.shared.generated.resources.label_create_team
import squadcall.app.shared.generated.resources.msg_edit_club_details
import squadcall.app.shared.generated.resources.label_number_prefix
import squadcall.app.shared.generated.resources.label_search_players
import squadcall.app.shared.generated.resources.msg_no_players_admin_subtitle
import squadcall.app.shared.generated.resources.msg_no_players_admin_subtitle_no_club_players
import squadcall.app.shared.generated.resources.msg_no_players_filter
import squadcall.app.shared.generated.resources.msg_no_age_groups_admin_subtitle
import squadcall.app.shared.generated.resources.msg_no_age_groups_member_subtitle
import squadcall.app.shared.generated.resources.msg_no_age_groups_title
import squadcall.app.shared.generated.resources.msg_no_seasons_admin_subtitle
import squadcall.app.shared.generated.resources.msg_no_seasons_member_subtitle
import squadcall.app.shared.generated.resources.msg_no_seasons_title
import squadcall.app.shared.generated.resources.msg_no_teams_admin_subtitle
import squadcall.app.shared.generated.resources.msg_no_teams_filter
import squadcall.app.shared.generated.resources.msg_no_teams_member_subtitle
import squadcall.app.shared.generated.resources.tab_age_groups
import squadcall.app.shared.generated.resources.tab_home
import squadcall.app.shared.generated.resources.tab_matches
import squadcall.app.shared.generated.resources.tab_more
import squadcall.app.shared.generated.resources.tab_players
import squadcall.app.shared.generated.resources.tab_teams
import squadcall.app.shared.generated.resources.title_account
import squadcall.app.shared.generated.resources.title_club_details
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClubDetailsScreen(
    clubId: String,
    // False for the single-club user's root screen (see AppNavigation / Screen.ClubDetails.isRootClub)
    // -- Dashboard was popped off the back stack in that case, so there's nowhere to go back to.
    showBackButton: Boolean = true,
    onNavigateBack: () -> Unit,
    onNavigateToTeam: (String) -> Unit,
    onNavigateToPlayer: (String) -> Unit,
    // Takes the club's name because CreateSeasonScreen/CreateAgeGroupsScreen/CreateTeamsScreen show it
    // in their header, and the only place that name is loaded is here.
    onNavigateToCreateSeason: (clubName: String) -> Unit,
    // The Create Age Groups screen has its own season picker, so it only needs an optional
    // pre-selection: a concrete season id when the entry point already implies one (a specific
    // season's "no age groups" state), or null from the overflow menu where the user should choose.
    onNavigateToCreateAgeGroups: (clubName: String, sport: SportType, initialSeasonId: String?) -> Unit,
    // The Create Teams screen has its own season + age-group pickers; [ageGroupId] preselects one (a
    // coach's create action from the More panel is scoped to the age group they picked).
    onNavigateToCreateTeams: (clubName: String, sport: SportType, ageGroupId: String?) -> Unit,
    // The Add Players screen picks the age group itself.
    onNavigateToAddPlayersToAgeGroup: (clubName: String) -> Unit,
    onNavigateToCreatePlayers: (clubName: String, ageGroupId: String?) -> Unit,
    // Registers a brand-new person to the club (by email); assigning them a role in a specific age
    // group happens separately, from that age group's own screen.
    onNavigateToCreateStaff: (clubName: String) -> Unit,
    onNavigateToAgeGroup: (ageGroupId: String) -> Unit,
    onNavigateToMatch: (matchId: String) -> Unit,
    // Club Details is now the primary hub for every user (single-club users never see Dashboard, see
    // Screen.ClubDetails.isRootClub), so it carries its own direct route to Account/logout instead of
    // only being reachable from Dashboard's top bar.
    onNavigateToAccount: () -> Unit,
    onNavigateToEditClub: () -> Unit,
    // The club's player list -- its own screen, not a tab under this bottom bar.
    onNavigateToPlayers: () -> Unit = {},
    onNavigateToOpponents: () -> Unit = {},
    // A Home missing-plan alert: the plan editor of that age group and period.
    onNavigateToEditPlan: (ageGroupId: String, level: TrainingPlanLevel, periodStart: LocalDate) -> Unit = { _, _, _ -> },
    onNavigateToRateSession: (sessionId: String) -> Unit = {},
    // The More panel's "Switch club" (2+ clubs) and Log out.
    onSwitchClub: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    // True exactly once, right after returning from a Create* screen having created something --
    // forces a reload past loadClubDetails' "already have this club" guard, since Koin scopes this
    // ViewModel to the nav back-stack entry (so popping back here reuses stale state).
    refreshClubDetails: Boolean = false,
    viewModel: ClubDetailsViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val uiState = viewModel.state.collectSettledState()
        val moreAccount by viewModel.moreAccount.collectAsStateWithLifecycle()
        ClubDetailsContent(
            uiState = uiState,
            moreAccount = moreAccount,
            actions = viewModel,
            clubId = clubId,
            showBackButton = showBackButton,
            onNavigateBack = onNavigateBack,
            onNavigateToTeam = onNavigateToTeam,
            onNavigateToPlayer = onNavigateToPlayer,
            onNavigateToCreateSeason = onNavigateToCreateSeason,
            onNavigateToCreateAgeGroups = onNavigateToCreateAgeGroups,
            onNavigateToCreateTeams = onNavigateToCreateTeams,
            onNavigateToAddPlayersToAgeGroup = onNavigateToAddPlayersToAgeGroup,
            onNavigateToCreatePlayers = onNavigateToCreatePlayers,
            onNavigateToCreateStaff = onNavigateToCreateStaff,
            onNavigateToAgeGroup = onNavigateToAgeGroup,
            onNavigateToMatch = onNavigateToMatch,
            onNavigateToAccount = onNavigateToAccount,
            onNavigateToEditClub = onNavigateToEditClub,
            onNavigateToPlayers = onNavigateToPlayers,
            onNavigateToOpponents = onNavigateToOpponents,
            onNavigateToEditPlan = onNavigateToEditPlan,
            onNavigateToRateSession = onNavigateToRateSession,
            onSwitchClub = onSwitchClub,
            onLoggedOut = onLoggedOut,
            refreshClubDetails = refreshClubDetails
        )
    }
}

@Composable
private fun ClubDetailsTabContent(
    state: ClubDetailsUiState.Idle,
    selectedTab: Int,
    clubId: String,
    actions: ClubDetailsActions,
    onNavigateToTeam: (String) -> Unit,
    onNavigateToPlayer: (String) -> Unit,
    onNavigateToCreateAgeGroups: (clubName: String, sport: SportType, initialSeasonId: String?) -> Unit,
    onNavigateToCreateTeams: (clubName: String, sport: SportType, ageGroupId: String?) -> Unit,
    sport: SportType,
    onNavigateToCreatePlayers: (clubName: String, ageGroupId: String?) -> Unit,
    onNavigateToAddPlayersToAgeGroup: (clubName: String) -> Unit,
    onNavigateToAgeGroup: (ageGroupId: String) -> Unit,
    onNavigateToMatch: (matchId: String) -> Unit,
    onNavigateToEditPlan: (ageGroupId: String, level: TrainingPlanLevel, periodStart: LocalDate) -> Unit,
    onNavigateToRateSession: (sessionId: String) -> Unit,
    clubName: String
) {
    // Copying an age group from the coach app (TECHNICAL_DECISIONS §81): an admin or coordinator, when it's installed.
    var importing by remember { mutableStateOf<AgeGroupHandoff?>(null) }
    val importHandoff = rememberAgeGroupHandoff(COACH_APP_PACKAGES) { importing = it }
    // The import is shown only when the server's feature flag is on, and the coach app is installed.
    val featureFlags by koinInject<FeatureFlagsStore>().flags.collectAsStateWithLifecycle()
    // A failed copy closes its dialog (the grant is used up), so the failure is said in a snackbar here.
    val importSnackbar = remember { SnackbarHostState() }
    val importFailedText = stringResource(Res.string.import_dialog_import_failed)
    var importFailures by remember { mutableIntStateOf(0) }
    // The last one wasn't a failure: no answer in time, the server goes on with the copy (TECHNICAL_DECISIONS §81).
    var importStillRunning by remember { mutableStateOf(false) }
    val importStillRunningText = stringResource(Res.string.import_still_running)
    LaunchedEffect(importFailures) {
        if (importFailures > 0) importSnackbar.showSnackbar(if (importStillRunning) importStillRunningText else importFailedText)
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            importing?.let { handoff ->
                AgeGroupImportDialog(
                    clubId = clubId,
                    clubSport = sport,
                    ownPlan = null,
                    handoff = handoff,
                    onImported = {
                        importing = null
                        actions.loadClubDetails(clubId, forceReload = true)
                    },
                    onFailed = {
                        importing = null
                        importStillRunning = false
                        importFailures++
                    },
                    onStillRunning = {
                        importing = null
                        importStillRunning = true
                        importFailures++
                    },
                    onDismiss = { importing = null }
                )
            }
            when (selectedTab) {
                CLUB_TAB_HOME -> Box(Modifier.fillMaxSize()) {
                    // Pull-to-refresh: the tab stays under the small indicator; a failure is a snackbar.
                    val snackbarHostState = remember { SnackbarHostState() }
                    val refreshFailedText = stringResource(Res.string.msg_refresh_failed)
                    LaunchedEffect(state.homeRefreshFailed) {
                        if (state.homeRefreshFailed) {
                            actions.onHomeRefreshFailedShown()
                            snackbarHostState.showSnackbar(refreshFailedText)
                        }
                    }
                    PullToRefreshBox(isRefreshing = state.isRefreshingHome, onRefresh = { actions.refreshHome(clubId) }, modifier = Modifier.fillMaxSize()) {
                        HomeTab(
                            home = state.home,
                            onRetry = { actions.loadClubDetails(clubId, forceReload = true) },
                            onNavigateToAgeGroup = onNavigateToAgeGroup,
                            onNavigateToMatch = onNavigateToMatch,
                            clubLogoUrl = state.details?.club?.logoUrl,
                            onEditPlan = onNavigateToEditPlan,
                            onRateSession = onNavigateToRateSession
                        )
                    }
                    SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
                }

                CLUB_TAB_TEAMS -> {
                    TeamFilterSection(state = state, actions = actions)
                    // The club-wide "no age groups" state above only fires when *no* season has any; once
                    // some do, narrowing the season filter to one that still has none would otherwise just
                    // show an empty team list with no hint that an age group is what's missing.
                    PullToRefreshBox(isRefreshing = state.isRefreshingDetails, onRefresh = { actions.refreshDetails(clubId) }, modifier = Modifier.weight(1f)) {
                        when {
                            state.selectedSeasonId != null &&
                                state.availableAgeGroupsForTeams().isEmpty() ->
                                NoAgeGroupsState(
                                    canEditClub = state.canEditClub,
                                    onCreateAgeGroupClick = {
                                        onNavigateToCreateAgeGroups(clubName, sport, state.selectedSeasonId)
                                    }
                                )

                            // Age groups exist for this scope but no team matches the current filters --
                            // offer a coordinator a way to add one (CreateTeamsUseCase requires COORDINATOR+).
                            state.filteredTeams.isEmpty() ->
                                NoTeamsState(
                                    canEditClub = state.canEditClub,
                                    onCreateTeamClick = { onNavigateToCreateTeams(clubName, sport, null) }
                                )

                            else -> TeamList(state.filteredTeams, state.home, onNavigateToTeam, onNavigateToMatch)
                        }
                    }
                }

                CLUB_TAB_AGE_GROUPS -> {
                    AgeGroupsFilterSection(state = state, actions = actions)
                    if (state.canEditClub && importHandoff.installed && featureFlags.ageGroupImport) {
                        TextButton(onClick = importHandoff::start, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(Res.string.club_details_import_age_groups), color = PitchGreen, fontWeight = FontWeight.Bold)
                        }
                    }
                    val ageGroups = state.ageGroupsForAgeGroupsTab()
                    PullToRefreshBox(isRefreshing = state.isRefreshingDetails, onRefresh = { actions.refreshDetails(clubId) }, modifier = Modifier.weight(1f)) {
                        if (ageGroups.isEmpty()) {
                            // Some other season has age groups (the club-wide "none at all" case is handled
                            // above), but the selected one doesn't -- offer creating one in that season.
                            NoAgeGroupsState(
                                canEditClub = state.canEditClub,
                                onCreateAgeGroupClick = {
                                    onNavigateToCreateAgeGroups(clubName, sport, state.selectedAgeGroupsSeasonId)
                                }
                            )
                        } else {
                            val teams = state.details?.teams.orEmpty()
                            val club = state.details?.club
                            AgeGroupList(
                                ageGroups = ageGroups,
                                clubName = club?.name ?: clubName,
                                clubLogoUrl = club?.logoUrl,
                                teamsFor = { ag -> teams.filter { it.ageGroupId == ag }.map { it.name } },
                                // The soonest of its teams' next games (the club Home has each team's).
                                nextGameFor = { ag ->
                                    val ids = teams.filter { it.ageGroupId == ag }.map { it.id }.toSet()
                                    state.home?.nextUp?.filter { it.teamId in ids }?.minByOrNull { it.dateTime }
                                },
                                // The club Home's items that are each age group's (its age group Home lists the same).
                                openItemsFor = { ag -> state.home?.alerts?.openItemsFor(ag) ?: 0 },
                                onAgeGroupClick = onNavigateToAgeGroup
                            )
                        }
                    }
                }

                // Matches — the club-wide fixture list (see MatchesTab.kt).
                else -> MatchesTab(
                    state = state,
                    actions = actions,
                    onGoToAgeGroups = { actions.onTabSelected(CLUB_TAB_AGE_GROUPS) },
                    onNavigateToMatch = onNavigateToMatch
                )
            }
        }
        SnackbarHost(importSnackbar, Modifier.align(Alignment.BottomCenter))
    }
}


@Composable
private fun AgeGroupsFilterSection(
    state: ClubDetailsUiState.Idle,
    actions: ClubDetailsActions
) {
    val seasons = state.details?.seasons ?: return
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(FilterRowPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item {
            // Season only, and no "All seasons": an age group only means something within one season.
            FilterSelector(
                selectedOption = seasons.find { it.id == state.selectedAgeGroupsSeasonId }?.name
                    ?: seasons.firstOrNull()?.name.orEmpty(),
                options = seasons.map { it.id to it.name },
                onOptionSelected = actions::onAgeGroupsSeasonSelected
            )
        }
    }
}

/** The narrowest an age group or team card gets before the grid drops a column. */
private val CardMinWidth = 320.dp

@Composable
private fun AgeGroupList(
    ageGroups: List<com.sportssoftw.squadcall.model.AgeGroup>,
    clubName: String,
    clubLogoUrl: String?,
    teamsFor: (ageGroupId: String) -> List<String>,
    nextGameFor: (ageGroupId: String) -> ClubHomeNextUp?,
    openItemsFor: (ageGroupId: String) -> Int,
    onAgeGroupClick: (ageGroupId: String) -> Unit
) {
    // As many columns of cards as fit: one on a phone, more on a wide screen.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(CardMinWidth),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = ScreenPadding.Horizontal, end = ScreenPadding.Horizontal, bottom = ScreenPadding.Bottom, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(ageGroups) { ageGroup ->
            AgeGroupCard(
                ageGroup = ageGroup,
                clubName = clubName,
                clubLogoUrl = clubLogoUrl,
                teams = teamsFor(ageGroup.id),
                next = nextGameFor(ageGroup.id),
                openItems = openItemsFor(ageGroup.id),
                onClick = { onAgeGroupClick(ageGroup.id) }
            )
        }
    }
}

// The card's greys, as the coach app's age group card (#5C5C5C, #303030).
private val AgeGroupSecondaryText = CarbonGray.copy(alpha = 0.72f)
private val AgeGroupTeamsText = CarbonGray.copy(alpha = 0.9f)

/**
 * One age group, as the coach app's age group card: its crest (its own logo, else the club's), its name, how many
 * items are open there ("3 open", none at zero), its birth years and teams, a chevron, then its next game.
 */
@Composable
private fun AgeGroupCard(
    ageGroup: com.sportssoftw.squadcall.model.AgeGroup,
    clubName: String,
    clubLogoUrl: String?,
    teams: List<String>,
    next: ClubHomeNextUp?,
    openItems: Int,
    onClick: () -> Unit
) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = SectionShape, color = Color.White, border = SectionBorder) {
        Column {
            Row(Modifier.padding(start = 12.dp, top = 12.dp, end = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ClubCrest(clubName, ageGroup.logoUrl ?: clubLogoUrl, size = 48.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        ageGroup.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = DeepCarbon,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    OpenItemsCountBadge(openItems)
                    Text(bornLine(ageGroup), style = MaterialTheme.typography.bodySmall, color = AgeGroupSecondaryText)
                    Text(
                        teamsLine(teams),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = AgeGroupTeamsText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    painterResource(Res.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = CarbonGray.copy(alpha = 0.4f),
                    modifier = Modifier.padding(top = 14.dp).size(20.dp)
                )
            }
            if (next != null) {
                HorizontalDivider(color = CarbonGray.copy(alpha = 0.08f))
                Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(Res.drawable.ic_calendar), contentDescription = null, tint = PitchGreen, modifier = Modifier.size(14.dp))
                    Text(
                        nextGameLine(next.dateTime, next.opponentName),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = DeepGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamFilterSection(
    state: ClubDetailsUiState.Idle,
    actions: ClubDetailsActions
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = FilterRowPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item {
            FilterSelector(
                selectedOption = state.details?.seasons?.find { it.id == state.selectedSeasonId }?.name
                    ?: stringResource(Res.string.label_all_seasons),
                options = listOf(null to stringResource(Res.string.label_all_seasons)) +
                        (state.details?.seasons?.map { it.id to it.name } ?: emptyList()),
                onOptionSelected = actions::onSeasonSelected
            )
        }
        item {
            FilterSelector(
                selectedOption = state.details?.ageGroups?.find { it.id == state.selectedAgeGroupId }?.name
                    ?: stringResource(Res.string.label_all_ages),
                options = listOf(null to stringResource(Res.string.label_all_ages)) +
                        state.availableAgeGroupsForTeams().map { it.id to it.name },
                onOptionSelected = actions::onAgeGroupSelected
            )
        }
    }
}

@Composable
internal fun <T> FilterSelector(
    selectedOption: String,
    options: List<Pair<T, String>>,
    onOptionSelected: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        Surface(
            modifier = Modifier
                .height(44.dp)
                .clickable { expanded = true },
            shape = RoundedCornerShape(12.dp),
            // White on the screen's grey, outlined like a section.
            color = Color.White,
            border = SectionBorder
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = selectedOption,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = DeepCarbon,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("▾", color = DeepCarbon, fontWeight = FontWeight.Bold)
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(Color.White)
        ) {
            options.forEach { (value, name) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = name,
                            color = if (selectedOption == name) PitchGreen else DeepCarbon,
                            fontWeight = if (selectedOption == name) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    onClick = {
                        onOptionSelected(value)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun TeamList(teams: List<Team>, home: ClubHome?, onNavigateToTeam: (String) -> Unit, onNavigateToMatch: (String) -> Unit) {
    // Callers only reach here with a non-empty list -- the empty case is handled one level up by
    // NoTeamsState (which also offers a coordinator the "create a team" action).
    LazyVerticalGrid(
        columns = GridCells.Adaptive(CardMinWidth),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = ScreenPadding.Horizontal, end = ScreenPadding.Horizontal, bottom = ScreenPadding.Bottom, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(teams) { team ->
            // As the age group Home's team card: the name, the last results (newest first, each opening its
            // game) and the next game, both from the club Home.
            val next = home?.nextUp?.firstOrNull { it.teamId == team.id }
            TeamSummaryCard(
                name = team.name,
                onClick = { onNavigateToTeam(team.id) },
                form = home?.recentResults?.get(team.id).orEmpty().map { TeamFormEntry(it.matchId, it.result(), it) },
                onOpenMatch = onNavigateToMatch,
                nextLabel = next?.let { "${kickoffLabel(it.dateTime)} vs ${it.opponentName}" }
            )
        }
    }
}

@Composable
internal fun PlayerList(
    players: List<Player>,
    onNavigateToPlayer: (String) -> Unit,
    // Null without the permission: no ✕. Never offered on a player already disabled.
    onDisable: ((Player) -> Unit)? = null,
    // Null without the permission: no "Reactivate". Only offered on a disabled player.
    onReactivate: ((Player) -> Unit)? = null,
    // The list is a page at a time: the next one loads as it nears its end.
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    // Items above the players that scroll with them (the filters on a phone lying down). With a
    // header, [players] may be empty: the header then carries the empty state too.
    header: (LazyListScope.() -> Unit)? = null
) {
    // Without a header, callers only reach here with a non-empty list -- the empty case is handled one
    // level up by NoPlayersState (which also offers the right "add players" action).
    val listState = rememberLazyListState()
    LoadMoreEffect(listState, enabled = hasMore && !loadingMore, onLoadMore = onLoadMore)
    // Centred on a wide screen, the whole width still scrolling.
    BoxWithConstraints(Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = readableListPadding(top = if (header != null) ScreenPadding.Top else 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        header?.invoke(this)
        items(players, key = { it.id }) { player ->
            PlayerCard(
                player,
                onClick = { onNavigateToPlayer(player.id) },
                onDisable = onDisable?.takeIf { player.active }?.let { { it(player) } },
                onReactivate = onReactivate?.takeIf { !player.active }?.let { { it(player) } }
            )
        }
        loadingMoreItem(loadingMore)
    }
    }
}

@Composable
private fun PlayerCard(player: Player, onClick: () -> Unit, onDisable: (() -> Unit)? = null, onReactivate: (() -> Unit)? = null) {
    // A disabled player stays listed (their data is kept), faded and tagged "Disabled".
    val faded = if (player.active) 1f else 0.45f
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        // Flat, outlined in grey, like every section (SectionCard).
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = SectionBorder
    ) {
        Row(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerBadge(player.photoUrl, player.shirtNumber, Modifier.alpha(faded), photoSize = 40.dp)
            Spacer(modifier = Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${player.firstName} ${player.lastName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = DeepCarbon.copy(alpha = faded)
                )
                if (!player.active) {
                    Text(
                        stringResource(Res.string.label_player_disabled),
                        modifier = Modifier.padding(vertical = 2.dp).background(CarbonGray.copy(alpha = 0.08f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = DeepCarbon.copy(alpha = 0.6f)
                    )
                }
                val caption = listOfNotNull(
                    player.shirtNumber?.let { stringResource(Res.string.label_number_prefix, it.toString()) },
                    player.position?.let { stringResource(it.labelRes()) }
                ).joinToString(" · ")
                if (caption.isNotEmpty()) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = DeepCarbon.copy(alpha = 0.7f * faded)
                    )
                }
            }
            if (onDisable != null) {
                IconButton(onClick = onDisable, modifier = Modifier.size(32.dp)) {
                    Icon(
                        painterResource(Res.drawable.ic_close),
                        stringResource(Res.string.cd_disable_player, "${player.firstName} ${player.lastName}"),
                        tint = DeepCarbon.copy(alpha = 0.45f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (onReactivate != null) {
                TextButton(onClick = onReactivate, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(stringResource(Res.string.btn_reactivate), color = PitchGreen, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ErrorState(error: String, onRetry: () -> Unit) {
    ErrorScreen(title = error, body = null, onRetry = onRetry)
}

@Composable
private fun NoSeasonsState(canEditClub: Boolean, onCreateSeasonClick: () -> Unit) {
    EmptyStateCallToAction(
        icon = Res.drawable.ic_calendar,
        title = stringResource(Res.string.msg_no_seasons_title),
        subtitle = stringResource(
            if (canEditClub) Res.string.msg_no_seasons_admin_subtitle else Res.string.msg_no_seasons_member_subtitle
        ),
        canAct = canEditClub,
        actionLabel = stringResource(Res.string.label_add_season),
        onActionClick = onCreateSeasonClick
    )
}

@Composable
internal fun NoAgeGroupsState(canEditClub: Boolean, onCreateAgeGroupClick: () -> Unit) {
    EmptyStateCallToAction(
        icon = Res.drawable.ic_age_group,
        title = stringResource(Res.string.msg_no_age_groups_title),
        subtitle = stringResource(
            if (canEditClub) Res.string.msg_no_age_groups_admin_subtitle else Res.string.msg_no_age_groups_member_subtitle
        ),
        canAct = canEditClub,
        actionLabel = stringResource(Res.string.label_create_age_group),
        onActionClick = onCreateAgeGroupClick
    )
}

// Shown on the Teams tab when age groups exist for the current scope but no team matches the active
// filters. Unlike the two states above this isn't a structural gap -- a plain member may just need to
// change the filters -- but a coordinator gets offered the same create action as the overflow menu.
@Composable
private fun NoTeamsState(canEditClub: Boolean, onCreateTeamClick: () -> Unit) {
    EmptyStateCallToAction(
        icon = Res.drawable.ic_teams,
        title = stringResource(Res.string.msg_no_teams_filter),
        subtitle = stringResource(
            if (canEditClub) Res.string.msg_no_teams_admin_subtitle else Res.string.msg_no_teams_member_subtitle
        ),
        canAct = canEditClub,
        actionLabel = stringResource(Res.string.label_create_team),
        onActionClick = onCreateTeamClick
    )
}

// Shown on the Players screen (ClubPlayersScreen) when no player matches the active filters. Two-step model: players are
// registered on the club first, then added to age-group pools. [hasClubPlayers] picks which step the
// button points at; a plain member with no edit rights just gets a "adjust the filters" nudge.
@Composable
internal fun NoPlayersState(
    canEditClub: Boolean,
    hasClubPlayers: Boolean,
    onAddPlayersToClub: () -> Unit,
    onAddPlayersToAgeGroup: () -> Unit
) {
    EmptyStateCallToAction(
        icon = Res.drawable.ic_player,
        title = stringResource(Res.string.msg_no_players_filter),
        subtitle = stringResource(
            when {
                !canEditClub -> Res.string.msg_no_teams_member_subtitle
                hasClubPlayers -> Res.string.msg_no_players_admin_subtitle
                else -> Res.string.msg_no_players_admin_subtitle_no_club_players
            }
        ),
        canAct = canEditClub,
        actionLabel = stringResource(
            if (hasClubPlayers) Res.string.label_add_players_to_age_group
            else Res.string.label_add_players_to_club
        ),
        onActionClick = if (hasClubPlayers) onAddPlayersToAgeGroup else onAddPlayersToClub
    )
}

/** The club's tabs, in [CLUB_TAB_HOME]..[CLUB_TAB_MATCHES] order, then More. */
private val ClubTabs = listOf(
    DetailTab(Res.drawable.ic_home, Res.string.tab_home),
    DetailTab(Res.drawable.ic_age_group, Res.string.tab_age_groups),
    DetailTab(Res.drawable.ic_teams, Res.string.tab_teams),
    DetailTab(Res.drawable.ic_calendar, Res.string.tab_matches),
    DetailTab(Res.drawable.ic_more, Res.string.tab_more)
)

/** The club screen's layout, with its actions behind [ClubDetailsActions] so it can be previewed. */
@Composable
private fun ClubDetailsContent(
    uiState: ClubDetailsUiState,
    moreAccount: MoreAccount?,
    actions: ClubDetailsActions,
    clubId: String,
    showBackButton: Boolean = true,
    onNavigateBack: () -> Unit,
    onNavigateToTeam: (String) -> Unit,
    onNavigateToPlayer: (String) -> Unit,
    onNavigateToCreateSeason: (clubName: String) -> Unit,
    onNavigateToCreateAgeGroups: (clubName: String, sport: SportType, initialSeasonId: String?) -> Unit,
    onNavigateToCreateTeams: (clubName: String, sport: SportType, ageGroupId: String?) -> Unit,
    onNavigateToAddPlayersToAgeGroup: (clubName: String) -> Unit,
    onNavigateToCreatePlayers: (clubName: String, ageGroupId: String?) -> Unit,
    onNavigateToCreateStaff: (clubName: String) -> Unit,
    onNavigateToAgeGroup: (ageGroupId: String) -> Unit,
    onNavigateToMatch: (matchId: String) -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToEditClub: () -> Unit,
    onNavigateToPlayers: () -> Unit = {},
    onNavigateToOpponents: () -> Unit = {},
    onNavigateToEditPlan: (ageGroupId: String, level: TrainingPlanLevel, periodStart: LocalDate) -> Unit = { _, _, _ -> },
    onNavigateToRateSession: (sessionId: String) -> Unit = {},
    onSwitchClub: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    refreshClubDetails: Boolean = false
) {
    val selectedTab = (uiState as? ClubDetailsUiState.Idle)?.selectedTab ?: CLUB_TAB_HOME
    val clubName = (uiState as? ClubDetailsUiState.Idle)?.details?.club?.name ?: ""
    val sport = (uiState as? ClubDetailsUiState.Idle)?.details?.club?.sport ?: SportType.FOOTBALL
    val canEditClub = (uiState as? ClubDetailsUiState.Idle)?.canEditClub ?: false

    LaunchedEffect(clubId) {
        actions.loadClubDetails(clubId)
    }

    // Not saved with the back-stack entry on purpose: opening a screen from the panel leaves it open
    // while that screen slides in over it, and coming back recreates this screen with the panel closed.
    var moreOpen by remember { mutableStateOf(false) }
    // The coach's age-group picker: which action it's for (Create team / Add players), or null.
    var pickerFor by remember { mutableStateOf<StringResource?>(null) }
    LaunchedEffect(moreOpen) { if (moreOpen) actions.loadMoreAccount() }

    LaunchedEffect(refreshClubDetails) {
        if (refreshClubDetails) {
            actions.loadClubDetails(clubId, forceReload = true)
        }
    }

    // "More" opens the full-screen panel (design 37) -- Players, the create actions and Account all
    // live there -- and shows as selected while it's open.
    val clubTabs = ClubTabs
    val selectedIndex = if (moreOpen) clubTabs.lastIndex else selectedTab
    val onTabClick: (Int) -> Unit = { i -> if (i == clubTabs.lastIndex) moreOpen = !moreOpen else actions.onTabSelected(i) }
    val hasTabs = (uiState as? ClubDetailsUiState.Idle)?.details != null

    Box(Modifier.fillMaxSize()) {
    // From a medium-width window up (a phone on its side, a tablet, desktop), the tabs move to a rail
    // on the left, as on Team and Age Group details.
    val rail = useNavigationRail()
    Row(Modifier.fillMaxSize()) {
    if (rail && hasTabs) DetailRail(clubTabs, selectedIndex, onTabClick)
    Scaffold(
        contentWindowInsets = ScreenWindowInsets,
        containerColor = ScreenBackground,
        modifier = Modifier.weight(1f).besideRail(rail && hasTabs),
        topBar = {
            SquadcallTopBar(
                title = (uiState as? ClubDetailsUiState.Idle)?.details?.club?.name
                    ?: stringResource(Res.string.title_club_details),
                showBackButton = showBackButton,
                onNavigateBack = onNavigateBack
                // No account icon here any more: Account lives at the top of the More panel (design 37).
            )
        },
        bottomBar = {
            // Only meaningful once the club details actually loaded -- while loading, or if the
            // fetch failed (Idle.details stays null), there's nothing for the tabs to show.
            if (!rail && hasTabs) DetailBottomBar(clubTabs, selectedIndex, onTabClick)
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(ScreenBackground)
        ) {
            when (val state = uiState) {
                is ClubDetailsUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = PitchGreen)
                    }
                }

                is ClubDetailsUiState.Idle -> when {
                    state.error != null ->
                        ErrorState(state.error, onRetry = { actions.loadClubDetails(clubId) })
                    // Everything below (teams, players, filters) is season-scoped, so with no seasons
                    // there is nothing meaningful to show. Only an admin/coordinator can fix this
                    // (CreateSeasonUseCase requires COORDINATOR+), so they get offered a way to create
                    // one; a plain member just sees that there are none yet.
                    state.showNoSeasonsState ->
                        NoSeasonsState(
                            canEditClub = state.canEditClub,
                            onCreateSeasonClick = { onNavigateToCreateSeason(clubName) }
                        )

                    // One level down from the above: seasons exist, but nothing has been organised
                    // into age groups yet, so teams and players still have nothing to attach to. Same
                    // permission gate as seasons (CreateAgeGroupsUseCase also requires COORDINATOR+).
                    state.showNoAgeGroupsState ->
                        NoAgeGroupsState(
                            canEditClub = state.canEditClub,
                            onCreateAgeGroupClick = {
                                // Whole club has no age groups yet: seed the screen's picker with the
                                // most recently started season, still overridable there.
                                onNavigateToCreateAgeGroups(
                                    clubName,
                                    sport,
                                    state.details?.seasons?.maxByOrNull { it.startDate }?.id
                                )
                            }
                        )

                    state.details != null ->
                        ClubDetailsTabContent(
                            state = state,
                            selectedTab = selectedTab,
                            clubId = clubId,
                            actions = actions,
                            onNavigateToTeam = onNavigateToTeam,
                            onNavigateToPlayer = onNavigateToPlayer,
                            onNavigateToCreateAgeGroups = onNavigateToCreateAgeGroups,
                            onNavigateToCreateTeams = onNavigateToCreateTeams,
                            sport = sport,
                            onNavigateToCreatePlayers = onNavigateToCreatePlayers,
                            onNavigateToAddPlayersToAgeGroup = onNavigateToAddPlayersToAgeGroup,
                            onNavigateToAgeGroup = onNavigateToAgeGroup,
                            onNavigateToMatch = onNavigateToMatch,
                            onNavigateToEditPlan = onNavigateToEditPlan,
                            onNavigateToRateSession = onNavigateToRateSession,
                            clubName = clubName
                        )
                }
            }
        }
    }

    }

    val details = (uiState as? ClubDetailsUiState.Idle)?.details
    if (details != null) {
        val groups = moreGroups(
            details = details,
            // Players is its own screen now; it slides in over the open panel like the other rows.
            onPlayers = onNavigateToPlayers,
            onOpponents = onNavigateToOpponents,
            onClubSettings = onNavigateToEditClub,
            onAddSeason = { onNavigateToCreateSeason(clubName) },
            onCreateAgeGroup = { if (details.seasons.isNotEmpty()) onNavigateToCreateAgeGroups(clubName, sport, null) },
            onCreateTeam = { scoped ->
                when {
                    !scoped -> onNavigateToCreateTeams(clubName, sport, null)
                    details.createTeamAgeGroupIds.size == 1 -> onNavigateToCreateTeams(clubName, sport, details.createTeamAgeGroupIds.single())
                    // The picker is a dialog over the club screen, so the panel closes first.
                    else -> { moreOpen = false; pickerFor = Res.string.more_create_team }
                }
            },
            onAddPlayers = { scoped ->
                when {
                    !scoped -> onNavigateToCreatePlayers(clubName, null)
                    details.createPlayersAgeGroupIds.size == 1 -> onNavigateToCreatePlayers(clubName, details.createPlayersAgeGroupIds.single())
                    else -> { moreOpen = false; pickerFor = Res.string.more_add_players }
                }
            },
            onNewStaff = { onNavigateToCreateStaff(clubName) },
            onAccount = onNavigateToAccount,
            onSwitchClub = onSwitchClub,
            clubCount = moreAccount?.clubCount ?: 1
        )
        ClubMorePanel(
            open = moreOpen,
            account = moreAccount,
            viewer = MoreViewer(details.viewerRole, details.viewerAgeGroups, details.club.name),
            groups = groups,
            onOpenAccount = onNavigateToAccount,
            onLogOut = { moreOpen = false; actions.logout(onLoggedOut) },
            onClose = { moreOpen = false }
        )
        pickerFor?.let { action ->
            val ids = if (action == Res.string.more_create_team) details.createTeamAgeGroupIds else details.createPlayersAgeGroupIds
            AgeGroupPickerDialog(
                title = action,
                ageGroups = details.ageGroups.filter { it.id in ids }.sortedByDescending { it.endYear },
                teamCount = { agId -> details.teams.count { it.ageGroupId == agId } },
                onPick = { ag ->
                    pickerFor = null
                    if (action == Res.string.more_create_team) onNavigateToCreateTeams(clubName, sport, ag.id)
                    else onNavigateToCreatePlayers(clubName, ag.id)
                },
                onDismiss = { pickerFor = null }
            )
        }
    }
    }
}

/** Does nothing: the previews' stand-in for [ClubDetailsViewModel]. */
private object PreviewClubDetailsActions : ClubDetailsActions {
    override fun loadClubDetails(clubId: String, forceReload: Boolean) {}
    override fun loadMoreAccount() {}
    override fun logout(onLoggedOut: () -> Unit) {}
    override fun onTabSelected(index: Int) {}
    override fun onSeasonSelected(seasonId: String?) {}
    override fun onAgeGroupSelected(ageGroupId: String?) {}
    override fun onAgeGroupsSeasonSelected(seasonId: String) {}
    override fun onMatchesSeasonSelected(seasonId: String?) {}
    override fun onMatchesAgeGroupSelected(ageGroupId: String?) {}
    override fun onMatchesTeamSelected(teamId: String?) {}
    override fun onMatchesStatusSelected(status: MatchesStatusFilter) {}
    override fun connectToClubMatchesUpdates(clubId: String) {}
    override fun disconnectFromClubMatchesUpdates() {}
    override fun refreshMatches(clubId: String) {}
    override fun refreshHome(clubId: String) {}
    override fun refreshDetails(clubId: String) {}
    override fun pullMatches(clubId: String) {}
    override fun onHomeRefreshFailedShown() {}
    override fun loadMoreMatches() {}
}

@Composable
private fun ClubDetailsPreviewOf(uiState: ClubDetailsUiState) {
    SquadcallTheme {
        ClubDetailsContent(
            uiState = uiState,
            moreAccount = null,
            actions = PreviewClubDetailsActions,
            clubId = "c1",
            onNavigateBack = { },
            onNavigateToTeam = { _ -> },
            onNavigateToPlayer = { _ -> },
            onNavigateToCreateSeason = { _ -> },
            onNavigateToCreateAgeGroups = { _, _, _ -> },
            onNavigateToCreateTeams = { _, _, _ -> },
            onNavigateToAddPlayersToAgeGroup = { _ -> },
            onNavigateToCreatePlayers = { _, _ -> },
            onNavigateToCreateStaff = { _ -> },
            onNavigateToAgeGroup = { _ -> },
            onNavigateToMatch = { _ -> },
            onNavigateToAccount = { },
            onNavigateToEditClub = { }
        )
    }
}

private fun previewClubDetails(): ClubDetails {
    val club = Club("c1", "CD Ribamar", status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL)
    val season = Season("s1", "c1", "26/27", SeasonType.EUROPEAN_YEAR, LocalDate(2026, 7, 1), LocalDate(2027, 6, 30), true)
    val ageGroup = AgeGroup("ag1", "c1", "Sub-15", "s1", 2011, 2012)
    val teams = listOf(
        Team("t1", "c1", "ag1", "s1", "Sub-15 A", "A", true, teamSize = 11),
        Team("t2", "c1", "ag1", "s1", "Sub-15 B", "B", true, teamSize = 7)
    )
    return ClubDetails(club, teams, listOf(season), listOf(ageGroup), canEditClub = true, ageGroupPlayerCounts = mapOf("ag1" to 18))
}

@Preview
@Composable
private fun ClubDetailsTeamsPreview() {
    val details = previewClubDetails()
    ClubDetailsPreviewOf(ClubDetailsUiState.Idle(details = details, filteredTeams = details.teams, selectedTab = CLUB_TAB_TEAMS, canEditClub = true))
}

private fun previewMatchesState(): ClubDetailsUiState.Idle {
    val now = Instant.fromEpochMilliseconds(1_793_000_000_000)
    val matches = listOf(
        Match("m1", "c1", "t1", "o1", dateTime = now, status = MatchStatus.SCHEDULED),
        Match("m2", "c1", "t2", "o2", dateTime = now, status = MatchStatus.FINISHED)
    )
    return ClubDetailsUiState.Idle(
        details = previewClubDetails(),
        selectedTab = CLUB_TAB_MATCHES,
        matches = matches,
        matchScores = mapOf("m2" to MatchScore("m2", 3, 1)),
        opponents = listOf(Opponent("o1", "c1", "Académica"), Opponent("o2", "c1", "Belenenses")),
        matchesStatus = MatchesStatusFilter.ALL,
        matchesLoaded = true,
        matchesHasMore = true,
        matchesLoadingMore = true,
        anyMatches = true
    )
}

@Preview
@Composable
private fun ClubDetailsMatchesPreview() {
    ClubDetailsPreviewOf(previewMatchesState())
}

@Preview(widthDp = 900, heightDp = 480)
@Composable
private fun ClubDetailsMatchesLandscapePreview() {
    ClubDetailsPreviewOf(previewMatchesState())
}

@Preview
@Composable
private fun ClubDetailsAgeGroupsPreview() {
    ClubDetailsPreviewOf(ClubDetailsUiState.Idle(details = previewClubDetails(), selectedTab = CLUB_TAB_AGE_GROUPS, canEditClub = true))
}

