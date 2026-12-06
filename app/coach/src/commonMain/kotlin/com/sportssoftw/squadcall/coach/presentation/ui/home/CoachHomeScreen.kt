package com.sportssoftw.squadcall.coach.presentation.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.sportssoftw.squadcall.coach.domain.CoachAds
import com.sportssoftw.squadcall.coach.presentation.ads.rememberPrivacyOptions
import com.sportssoftw.squadcall.coach.presentation.ui.space.AgeGroupImportDialogs
import com.sportssoftw.squadcall.coach.presentation.ui.space.AgeGroupImportMessages
import com.sportssoftw.squadcall.coach.presentation.ui.space.rememberAgeGroupImport
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.SpaceAgeGroup
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.model.SpaceNextMatch
import com.sportssoftw.squadcall.model.SpacePlan
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.ui.components.AdBanner
import com.sportssoftw.squadcall.presentation.ui.components.ConfirmDialog
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.LargeWidth
import com.sportssoftw.squadcall.presentation.ui.components.PasswordConfirmDialog
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryIconFab
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.isWide
import com.sportssoftw.squadcall.presentation.ui.components.readableListPadding
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.coach.generated.resources.Res
import squadcall.app.coach.generated.resources.cd_coach_menu
import squadcall.app.coach.generated.resources.coach_home_no_age_groups
import squadcall.app.coach.generated.resources.coach_home_title
import squadcall.app.coach.generated.resources.home_add
import squadcall.app.coach.generated.resources.home_created
import squadcall.app.coach.generated.resources.home_created_no_crest
import squadcall.app.coach.generated.resources.home_loading
import squadcall.app.coach.generated.resources.home_locked_shared
import squadcall.app.coach.generated.resources.home_locked_shared_body
import squadcall.app.coach.generated.resources.home_locked_shared_no_owner
import squadcall.app.coach.generated.resources.home_menu_sign_out
import squadcall.app.coach.generated.resources.home_section_own
import squadcall.app.coach.generated.resources.home_section_shared
import squadcall.app.coach.generated.resources.home_sign_out_body
import squadcall.app.coach.generated.resources.home_sign_out_title
import squadcall.app.coach.generated.resources.home_welcome
import squadcall.app.coach.generated.resources.home_welcome_no_name
import squadcall.app.coach.generated.resources.ic_menu
import squadcall.app.coach.generated.resources.msg_coach_home_failed
import squadcall.app.coach.generated.resources.wizard_summary_age_groups
import squadcall.app.coach.generated.resources.wizard_summary_teams
import squadcall.app.shared.generated.resources.btn_ok
import squadcall.app.shared.generated.resources.leave_age_group
import squadcall.app.shared.generated.resources.leave_age_group_body
import squadcall.app.shared.generated.resources.leave_age_group_password
import squadcall.app.shared.generated.resources.leave_age_group_title
import squadcall.app.shared.generated.resources.msg_leave_age_group_failed
import squadcall.app.shared.generated.resources.msg_leave_age_group_wrong_password
import squadcall.app.shared.generated.resources.Res as SharedRes
import kotlin.time.Instant

/**
 * The coach app's home (design `CoachHome.dc.html`, "Os meus escalões"): the age groups the coach coaches, those
 * of their own space ("Created by you") then those shared with them ("Shared with you"), titled only when both
 * have some. Tapping a card opens the age group; a locked one of their own opens Plans; a locked one shared with
 * them (another coach's plan) offers leaving it, with their password. With no age groups, a welcome (or, for an
 * owner whose space has none, "No age groups yet") with creating them or joining with a code. Two columns on a
 * wide window. The "+" ([HomeAddSheet]) creates age groups, joins with a code, or imports one from the clubs app into
 * their own space, in place. The ☰ side menu ([HomeDrawer]) has their own space (or creating it), Plans (an owner),
 * Account and Sign out, after a confirmation. The root of the back stack.
 */
@Composable
fun CoachHomeScreen(
    onSignedOut: () -> Unit,
    onOpenAgeGroup: (ageGroupId: String) -> Unit,
    onOpenPlans: () -> Unit,
    // Into the coach's own space (null: none yet, the wizard sets it up with the first age groups).
    onCreateAgeGroups: (spaceId: String?) -> Unit,
    onJoinWithCode: () -> Unit,
    // The coach's own space (its opponents and settings).
    onOpenMySpace: (spaceId: String) -> Unit,
    onOpenAccount: () -> Unit,
    // Age groups the wizard just created, with how many teams and whether each got its crest: their cards are marked
    // "New" and a message says so, once ([onNewAgeGroupsShown]).
    newAgeGroupIds: List<String> = emptyList(),
    newTeams: Int = 0,
    crestSaved: Boolean = true,
    onNewAgeGroupsShown: () -> Unit = {},
    // Set when a screen opened from here changed something (age groups created, a code used).
    refresh: Boolean = false,
    onRefreshed: () -> Unit = {},
    viewModel: CoachHomeViewModel = koinViewModel()
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val leaveDialog by viewModel.leaveDialog.collectAsStateWithLifecycle()
    // The Free plan's banner stands for the coach's own space here (CoachAds.homeSpaceId).
    val adSpaceId by koinInject<CoachAds>().homeSpaceId.collectAsStateWithLifecycle()
    // A locked card shared with them, tapped: the dialog saying on whose plan, with leaving it.
    var lockedShared by remember { mutableStateOf<HomeTap.LockedShared?>(null) }

    LaunchedEffect(refresh) {
        if (refresh) {
            onRefreshed()
            viewModel.reloadKeepingContent()
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val createdMessage = if (newAgeGroupIds.isEmpty()) null else stringResource(
        if (crestSaved) Res.string.home_created else Res.string.home_created_no_crest,
        pluralStringResource(Res.plurals.wizard_summary_age_groups, newAgeGroupIds.size, newAgeGroupIds.size),
        pluralStringResource(Res.plurals.wizard_summary_teams, newTeams, newTeams)
    )
    val ok = stringResource(SharedRes.string.btn_ok)
    // Outlives this effect, which ends as soon as the new ids are taken (they're handed over once).
    val messageScope = rememberCoroutineScope()
    LaunchedEffect(createdMessage) {
        if (createdMessage == null) return@LaunchedEffect
        viewModel.showNewAgeGroups(newAgeGroupIds)
        onNewAgeGroupsShown()
        messageScope.launch { snackbar.showSnackbar(createdMessage, actionLabel = ok, duration = SnackbarDuration.Long) }
    }

    LaunchedEffect(Unit) {
        viewModel.navigationEvent.collect { event ->
            when (event) {
                CoachHomeNavigationEvent.NavigateToLogin -> onSignedOut()
            }
        }
    }

    val ownSpace = (uiState as? CoachHomeUiState.Loaded)?.ownSpace
    // Importing an age group from the clubs app into their own space, here (the space's details offer it too).
    val import = rememberAgeGroupImport()
    AgeGroupImportMessages(import, snackbar)
    CoachHomeContent(
        uiState = uiState,
        onRetry = viewModel::load,
        isRefreshing = isRefreshing,
        onRefresh = viewModel::refreshContent,
        onSignOut = viewModel::onSignOutClicked,
        onCardTap = { card ->
            when (val tap = cardTap(card)) {
                is HomeTap.Open -> onOpenAgeGroup(tap.ageGroupId)
                HomeTap.Plans -> onOpenPlans()
                is HomeTap.LockedShared -> lockedShared = tap
            }
        },
        // Into their own space only once the coach server says it has room (its plan popup otherwise); without
        // one, the wizard sets it up.
        onCreateAgeGroups = {
            val spaceId = ownSpace?.space?.id
            if (spaceId == null) onCreateAgeGroups(null) else import.askRoom(spaceId) { onCreateAgeGroups(spaceId) }
        },
        onJoinWithCode = onJoinWithCode,
        // Shown only when the import can run here (the server's flag, the clubs app installed).
        onImport = ownSpace?.takeIf { import.available }?.let { { import.start(it.space.id) } },
        onOpenMySpace = { ownSpace?.let { onOpenMySpace(it.space.id) } },
        onOpenAccount = onOpenAccount,
        onOpenPlans = onOpenPlans,
        adSpaceId = adSpaceId,
        onPrivacyOptions = rememberPrivacyOptions(),
        snackbar = snackbar
    )
    ownSpace?.let { space ->
        AgeGroupImportDialogs(import, space.space.id, space.space.sport, space.plan, onImported = viewModel::reloadKeepingContent)
    }

    lockedShared?.let { tap ->
        ConfirmDialog(
            title = tap.ownerName?.let { stringResource(Res.string.home_locked_shared, it) } ?: stringResource(Res.string.home_locked_shared_no_owner),
            body = stringResource(Res.string.home_locked_shared_body),
            confirmLabel = stringResource(SharedRes.string.leave_age_group),
            onConfirm = {
                lockedShared = null
                viewModel.onLeaveAgeGroupOpened(tap.ageGroupId)
            },
            onDismiss = { lockedShared = null }
        )
    }
    leaveDialog?.let { dialog ->
        PasswordConfirmDialog(
            title = stringResource(SharedRes.string.leave_age_group_title),
            body = stringResource(SharedRes.string.leave_age_group_body),
            password = dialog.password,
            onPasswordChanged = viewModel::onLeavePasswordChanged,
            confirmLabel = stringResource(SharedRes.string.leave_age_group),
            confirmEnabled = dialog.canLeave,
            onConfirm = { viewModel.leaveAgeGroup(dialog.ageGroupId, dialog.password) },
            onDismiss = viewModel::onLeaveAgeGroupDismissed,
            wrongPasswordMessage = stringResource(SharedRes.string.msg_leave_age_group_wrong_password),
            failedMessage = stringResource(SharedRes.string.msg_leave_age_group_failed),
            isWorking = dialog.isLeaving,
            error = dialog.error,
            passwordLabel = stringResource(SharedRes.string.leave_age_group_password)
        )
    }
}

@Composable
private fun CoachHomeContent(
    uiState: CoachHomeUiState,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
    onCardTap: (HomeCard) -> Unit = {},
    onCreateAgeGroups: () -> Unit = {},
    onJoinWithCode: () -> Unit = {},
    // Null when the import can't run here; the "+" offers it only with their own space too.
    onImport: (() -> Unit)? = null,
    onOpenMySpace: () -> Unit = {},
    onOpenAccount: () -> Unit = {},
    onOpenPlans: () -> Unit = {},
    adSpaceId: String? = null,
    // The ads' consent form again, where the user must be able to change it (the EU and UK); null otherwise.
    onPrivacyOptions: (() -> Unit)? = null,
    drawerState: DrawerState = rememberDrawerState(DrawerValue.Closed),
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    addSheetOpen: Boolean = false
) {
    val scope = rememberCoroutineScope()
    val loaded = uiState as? CoachHomeUiState.Loaded
    var showAddSheet by rememberSaveable { mutableStateOf(addSheetOpen) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    // Closes the menu, then does what was picked.
    fun fromMenu(action: () -> Unit): () -> Unit = { scope.launch { drawerState.close() }; action() }
    // Back closes the open menu first; Home is the stack's root, so without this it left the app.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = drawerState.isOpen,
        onBackCompleted = { scope.launch { drawerState.close() } }
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            HomeDrawer(
                user = loaded?.user,
                ownSpace = loaded?.ownSpace,
                spaceKnown = loaded != null,
                onMyAgeGroups = fromMenu {},
                onOpenMySpace = fromMenu(onOpenMySpace),
                onCreateSpace = fromMenu(onCreateAgeGroups),
                onOpenPlans = fromMenu(onOpenPlans),
                onOpenAccount = fromMenu(onOpenAccount),
                onPrivacyOptions = onPrivacyOptions?.let { fromMenu(it) },
                onSignOut = fromMenu { confirmSignOut = true }
            )
        }
    ) {
        Scaffold(
            contentWindowInsets = ScreenWindowInsets,
            containerColor = ScreenBackground,
            // The Free plan's banner, at the bottom.
            bottomBar = { AdBanner(spaceId = adSpaceId, alone = true) },
            snackbarHost = { SnackbarHost(snackbar) },
            // Not while loading, on an error or on the welcome. The Scaffold keeps it 16dp above the banner.
            floatingActionButton = {
                if (loaded?.showsFab == true) PrimaryIconFab(contentDescription = stringResource(Res.string.home_add), onClick = { showAddSheet = true })
            },
            topBar = {
                SquadcallTopBar(
                    title = stringResource(Res.string.coach_home_title),
                    showBackButton = false,
                    leadingIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(painterResource(Res.drawable.ic_menu), contentDescription = stringResource(Res.string.cd_coach_menu), tint = Color.White)
                        }
                    }
                )
            }
        ) { paddingValues ->
            when (uiState) {
                CoachHomeUiState.Loading -> HomeSkeleton(Modifier.fillMaxSize().padding(paddingValues))

                CoachHomeUiState.Failed -> ErrorScreen(title = stringResource(Res.string.msg_coach_home_failed), onRetry = onRetry, modifier = Modifier.fillMaxSize().padding(paddingValues))

                is CoachHomeUiState.Loaded -> PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                    when {
                        uiState.isNewcomer -> HomeWelcome(
                            title = uiState.user?.firstName?.takeIf { it.isNotBlank() }?.let { stringResource(Res.string.home_welcome, it) }
                                ?: stringResource(Res.string.home_welcome_no_name),
                            onCreateAgeGroups = onCreateAgeGroups,
                            onJoinWithCode = onJoinWithCode
                        )
                        // Their space has none left (and none is shared with them): the same two choices.
                        uiState.ownerWithoutAgeGroups -> HomeWelcome(
                            title = stringResource(Res.string.coach_home_no_age_groups),
                            onCreateAgeGroups = onCreateAgeGroups,
                            onJoinWithCode = onJoinWithCode
                        )
                        else -> AgeGroupGrid(uiState.sections, onCardTap)
                    }
                }
            }
        }
    }

    if (showAddSheet && loaded != null) {
        HomeAddSheet(
            items = addMenuItems(loaded.ownSpace).filter { it != AddMenuItem.IMPORT || onImport != null },
            hasOwnSpace = loaded.ownSpace != null,
            onCreateAgeGroups = onCreateAgeGroups,
            onJoinWithCode = onJoinWithCode,
            onImport = { onImport?.invoke() },
            onDismiss = { showAddSheet = false }
        )
    }
    if (confirmSignOut) {
        ConfirmDialog(
            title = stringResource(Res.string.home_sign_out_title),
            body = stringResource(Res.string.home_sign_out_body),
            // Red, the default: it ends the session.
            confirmLabel = stringResource(Res.string.home_menu_sign_out),
            onConfirm = {
                confirmSignOut = false
                onSignOut()
            },
            onDismiss = { confirmSignOut = false }
        )
    }
}

/** Home's widest content: 792dp, or 1040dp from Material's large width (the design's foldable and tablet). */
private fun homeMaxWidth(width: Dp): Dp = if (width >= LargeWidth) 1040.dp else 792.dp

/** The age groups: one column, or two on a wide window; each section's title only when both have age groups. */
@Composable
private fun AgeGroupGrid(sections: HomeSections, onCardTap: (HomeCard) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (isWide) 2 else 1
        val gap = if (columns == 2) 12.dp else 8.dp
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            // Room at the bottom for the "+" (56dp, 16dp above the banner), so it never covers the last card.
            contentPadding = readableListPadding(bottom = 88.dp, max = homeMaxWidth(maxWidth)),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            section("own", if (sections.showTitles) Res.string.home_section_own else null, sections.own, first = true, onCardTap)
            section("shared", if (sections.showTitles) Res.string.home_section_shared else null, sections.shared, first = sections.own.isEmpty(), onCardTap)
        }
    }
}

private fun LazyGridScope.section(
    key: String,
    title: StringResource?,
    cards: List<HomeCard>,
    first: Boolean,
    onCardTap: (HomeCard) -> Unit
) {
    if (cards.isEmpty()) return
    if (title != null) {
        item(key = "$key-title", span = { GridItemSpan(maxLineSpan) }) { SectionTitle(stringResource(title), cards.size, first) }
    }
    items(cards, key = { it.item.ageGroup.id }) { card -> HomeAgeGroupCard(card, onClick = { onCardTap(card) }) }
}

// A section's title and how many it has; the gap above sets it apart from the section before.
@Composable
private fun SectionTitle(title: String, count: Int, first: Boolean) {
    Row(Modifier.padding(start = 4.dp, end = 4.dp, top = if (first) 0.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = CarbonGray.copy(alpha = 0.72f))
        Text(" · $count", style = MaterialTheme.typography.labelLarge, color = CarbonGray.copy(alpha = 0.72f))
    }
}

/** The first load: four cards' shapes, in the list's own layout. */
@Composable
private fun HomeSkeleton(modifier: Modifier) {
    val loading = stringResource(Res.string.home_loading)
    BoxWithConstraints(modifier.semantics { contentDescription = loading }) {
        val columns = if (isWide) 2 else 1
        val gap = if (columns == 2) 12.dp else 8.dp
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = readableListPadding(max = homeMaxWidth(maxWidth)),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            userScrollEnabled = false
        ) {
            items(4) { HomeSkeletonCard() }
        }
    }
}

private fun previewClub(id: String, name: String) =
    Club(id = id, name = name, status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL)

private fun previewItem(id: String, spaceId: String, name: String, year: Int, teams: List<String>, next: String? = null, locked: Boolean = false) =
    SpaceAgeGroup(
        AgeGroup(id = id, clubId = spaceId, name = name, seasonId = "s1", startYear = year, endYear = year, teamSize = 7),
        teams = teams,
        nextMatch = next?.let { SpaceNextMatch("m-$id", Instant.parse("2026-11-14T10:00:00Z"), it) },
        locked = locked
    )

private fun previewSpace(space: Club, owner: Boolean, items: List<SpaceAgeGroup>, ownerName: String? = null) =
    SpaceAgeGroups(space, isOwner = owner, plan = SpacePlan("BASIC"), ageGroups = items.map { it.ageGroup }, ownerName = ownerName, items = items)

private val previewSpaces = listOf(
    previewSpace(
        previewClub("space-1", "Espaço de Ana Silva"), owner = true,
        items = listOf(
            previewItem("ag-1", "space-1", "Povoense - Sub 11", 2016, listOf("A", "B", "C"), next = "Benfica"),
            previewItem("ag-2", "space-1", "Povoense - Sub 12", 2015, listOf("A", "B"), next = "Loures"),
            previewItem("ag-3", "space-1", "CF Santa Iria - Sub 9", 2018, listOf("Santa Iria")),
            previewItem("ag-4", "space-1", "CF Santa Iria - Sub 11", 2016, listOf("A"), locked = true)
        )
    ),
    previewSpace(
        previewClub("space-2", "Espaço de João Pereira"), owner = false, ownerName = "João Pereira",
        items = listOf(
            previewItem("ag-5", "space-2", "Ericeira - Sub 11", 2016, listOf("Leões", "Tigres"), next = "Mafra"),
            previewItem("ag-6", "space-2", "Ericeira - Sub 12", 2015, listOf("A"), locked = true)
        )
    )
)

private fun previewLoaded(spaces: List<SpaceAgeGroups>, user: HomeUser? = null) =
    CoachHomeUiState.Loaded(homeSections(spaces, setOf("ag-1")), spaces.firstOrNull { it.isOwner }, user)

private val previewUser = HomeUser("Rui", "Rui Martins", "rui.martins@example.com")

@Preview
@Composable
private fun CoachHomePreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(previewSpaces), onRetry = {}, onSignOut = {}) }
}

@Preview(widthDp = 844, heightDp = 390)
@Composable
private fun CoachHomeLandscapePreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(previewSpaces), onRetry = {}, onSignOut = {}) }
}

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun CoachHomeTabletPreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(previewSpaces), onRetry = {}, onSignOut = {}) }
}

@Preview
@Composable
private fun CoachHomeJoinedOnlyPreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(previewSpaces.drop(1)), onRetry = {}, onSignOut = {}) }
}

@Preview
@Composable
private fun CoachHomeWelcomePreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(emptyList(), previewUser), onRetry = {}, onSignOut = {}) }
}

@Preview(widthDp = 844, heightDp = 390)
@Composable
private fun CoachHomeWelcomeLandscapePreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(emptyList(), previewUser), onRetry = {}, onSignOut = {}) }
}

@Preview
@Composable
private fun CoachHomeNoAgeGroupsPreview() {
    SquadcallTheme {
        CoachHomeContent(previewLoaded(listOf(previewSpace(previewClub("space-1", "Espaço de Ana Silva"), owner = true, items = emptyList())), previewUser), onRetry = {}, onSignOut = {})
    }
}

@Preview
@Composable
private fun CoachHomeLoadingPreview() {
    SquadcallTheme { CoachHomeContent(CoachHomeUiState.Loading, onRetry = {}, onSignOut = {}) }
}

@Preview
@Composable
private fun CoachHomeMenuPreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(previewSpaces, previewUser), onRetry = {}, onSignOut = {}, drawerState = rememberDrawerState(DrawerValue.Open)) }
}

@Preview
@Composable
private fun CoachHomeMenuNoSpacePreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(previewSpaces.drop(1), previewUser), onRetry = {}, onSignOut = {}, drawerState = rememberDrawerState(DrawerValue.Open)) }
}

@Preview(widthDp = 844, heightDp = 390)
@Composable
private fun CoachHomeMenuLandscapePreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(previewSpaces, previewUser), onRetry = {}, onSignOut = {}, drawerState = rememberDrawerState(DrawerValue.Open)) }
}

@Preview
@Composable
private fun CoachHomeAddSheetPreview() {
    SquadcallTheme { CoachHomeContent(previewLoaded(previewSpaces), onRetry = {}, onSignOut = {}, onImport = {}, addSheetOpen = true) }
}

@Preview
@Composable
private fun CoachHomeFailedPreview() {
    SquadcallTheme { CoachHomeContent(CoachHomeUiState.Failed, onRetry = {}, onSignOut = {}) }
}
