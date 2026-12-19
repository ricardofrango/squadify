package com.sportssoftw.squadcall.coach.presentation.navigation

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.CancellationException
import com.sportssoftw.squadcall.coach.domain.GetSpacesUseCase
import com.sportssoftw.squadcall.presentation.ui.components.LocalAdBanner
import com.sportssoftw.squadcall.coach.presentation.ads.CoachAdBanner
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.sportssoftw.squadcall.coach.presentation.ui.deleteaccount.DeleteAccountScreen
import com.sportssoftw.squadcall.coach.presentation.ui.home.CoachHomeScreen
import com.sportssoftw.squadcall.coach.presentation.ui.invite.InviteStaffScreen
import com.sportssoftw.squadcall.coach.presentation.ui.join.JoinWithCodeScreen
import com.sportssoftw.squadcall.coach.presentation.ui.space.SpaceDetailsScreen
import com.sportssoftw.squadcall.coach.presentation.ui.plans.PlansRoute
import com.sportssoftw.squadcall.coach.domain.OwnSpacePlan
import com.sportssoftw.squadcall.domain.config.FeatureFlagsStore
import com.sportssoftw.squadcall.presentation.ui.components.LocalPlans
import com.sportssoftw.squadcall.model.SpacePlan
import com.sportssoftw.squadcall.presentation.ui.components.LocalOwnSpace
import com.sportssoftw.squadcall.presentation.ui.components.LocalPlansEnabled
import com.sportssoftw.squadcall.presentation.ui.components.LocalSeePlans
import com.sportssoftw.squadcall.coach.presentation.ui.agegroups.AddAgeGroupsScreen
import com.sportssoftw.squadcall.domain.service.SessionEventBus
import com.sportssoftw.squadcall.presentation.navigation.AppNavigator
import com.sportssoftw.squadcall.presentation.navigation.bindToBrowserHistoryIfWeb
import com.sportssoftw.squadcall.presentation.navigation.initialDeepLinkRouteOrNull
import com.sportssoftw.squadcall.presentation.navigation.screenFromRoute
import com.sportssoftw.squadcall.presentation.navigation.KEY_CLUB_STRUCTURE_CHANGED
import com.sportssoftw.squadcall.presentation.navigation.KEY_PASSWORD_RESET_EMAIL
import com.sportssoftw.squadcall.presentation.navigation.accountScreens
import com.sportssoftw.squadcall.presentation.navigation.SPLASH_ENTRY
import com.sportssoftw.squadcall.presentation.navigation.Screen
import com.sportssoftw.squadcall.presentation.navigation.ScreenRegistry
import com.sportssoftw.squadcall.presentation.navigation.rememberAppNavigator
import com.sportssoftw.squadcall.presentation.navigation.screens
import com.sportssoftw.squadcall.presentation.navigation.sharedScreens
import com.sportssoftw.squadcall.presentation.navigation.toRoute
import com.sportssoftw.squadcall.presentation.ui.login.LoginScreen
import com.sportssoftw.squadcall.presentation.ui.register.RegisterScreen
import com.sportssoftw.squadcall.presentation.ui.splash.SplashScreen
import org.koin.compose.koinInject
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import com.sportssoftw.squadcall.presentation.navigation.PushLinkInbox
import com.sportssoftw.squadcall.presentation.navigation.isBeforeSignIn

// Duration of the app-wide screen transition, as in the clubs app.
private const val NAV_ANIM_MS = 300

// The age-group wizard -> Home: the ids it created (comma-separated: a result is a string, number or boolean), how
// many teams, and whether each got its crest. Home marks them "New" and says so once, then clears them.
private const val KEY_NEW_AGE_GROUPS = "newAgeGroups"
private const val KEY_NEW_TEAMS = "newTeams"
private const val KEY_CREST_SAVED = "crestSaved"

/**
 * The coach app's navigation (TECHNICAL_DECISIONS §72): sign-in (with Forgot password), then the coach's
 * age groups, from where they set up their own space, join one with a code, open their account, and open
 * the screens both apps share. No club list,
 * Club settings, seasons or training.
 */
@Composable
fun CoachNavigation(navigator: AppNavigator = rememberAppNavigator()) {
    // On web, the address the app was opened with (read once, before the history is bound below), and the
    // browser history bound to the back stack, so the address follows the screens and Back stays in the app.
    val deepLinkRoute = remember { initialDeepLinkRouteOrNull() }
    val registry = remember(navigator, deepLinkRoute) { coachScreens(navigator, deepLinkRoute) }
    LaunchedEffect(navigator, registry) {
        navigator.bindToBrowserHistoryIfWeb(accepts = registry::handles)
    }

    // The authenticated client gave up on a request after its own refresh-and-retry: the session is
    // over, from wherever the user is.
    val sessionEventBus = koinInject<SessionEventBus>()
    LaunchedEffect(Unit) {
        sessionEventBus.forceLogout.collect {
            navigator.navigate(Screen.Login) { popUpToRoot() }
        }
    }

    // A push notification tapped while the app is running (Android: CoachActivity.onNewIntent) opens
    // here, or after Sign in if signed out; Splash opens the cold-start one itself (PushLinks.kt).
    val pushLinkInbox = koinInject<PushLinkInbox>()
    LaunchedEffect(navigator) {
        combine(pushLinkInbox.link, snapshotFlow { navigator.currentBackStackEntry }.filterNotNull()) { link, entry -> link != null && !entry.screen.isBeforeSignIn() }
            .collect { ready ->
                if (!ready) return@collect
                val link = pushLinkInbox.take() ?: return@collect
                navigator.openBackStack(coachPushLinkBackStack(link))
            }
    }

    val parentOwner = LocalViewModelStoreOwner.current ?: remember {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }

    // The clubs app's transitions: forward slides in from the right, back is the reverse, and leaving
    // the splash screen fades.
    val push: ContentTransform =
        slideInHorizontally(tween(NAV_ANIM_MS, easing = FastOutSlowInEasing)) { it } togetherWith
            (slideOutHorizontally(tween(NAV_ANIM_MS, easing = FastOutSlowInEasing)) { -it / 4 } + fadeOut(tween(NAV_ANIM_MS), targetAlpha = 0.85f))
    val pop: ContentTransform =
        (slideInHorizontally(tween(NAV_ANIM_MS, easing = FastOutSlowInEasing)) { -it / 4 } + fadeIn(tween(NAV_ANIM_MS), initialAlpha = 0.85f)) togetherWith
            slideOutHorizontally(tween(NAV_ANIM_MS, easing = FastOutSlowInEasing)) { it }
    val fade: ContentTransform = fadeIn(tween(NAV_ANIM_MS)) togetherWith fadeOut(tween(NAV_ANIM_MS))

    // The own space and its plan, for the shared screens' plan boxes (the stats locks, and the Members tab,
    // Invite staff and Create age groups when the plan has no room), each with See plans.
    val ownSpacePlan = koinInject<OwnSpacePlan>()
    val ownSpace by ownSpacePlan.space.collectAsStateWithLifecycle()
    // Every plan as the server sends them, for the boxes' wording (loaded with the spaces, and by Plans).
    val plansResponse by ownSpacePlan.plans.collectAsStateWithLifecycle()
    // Home loads the spaces, and with them the own space and the plans. A notification can open a game
    // or a team with Home under it, never shown: then they're loaded here, once signed in, so the plan
    // boxes there have the plans' names and limits.
    val getSpacesUseCase = koinInject<GetSpacesUseCase>()
    // The plan UI is on only when the server's plans are (PLANS_ENABLED); off, no plan box or plan name shows.
    val featureFlags by koinInject<FeatureFlagsStore>().flags.collectAsStateWithLifecycle()
    val plansOn = featureFlags.plansEnabled
    LaunchedEffect(navigator, plansOn) {
        snapshotFlow { navigator.currentBackStackEntry?.screen }.filterNotNull()
            .map { screen -> !screen.isBeforeSignIn() && screen != Screen.CoachHome }
            .distinctUntilChanged()
            .collect { pastHome ->
                if (!plansOn || !pastHome || ownSpacePlan.plans.value != null) return@collect
                try {
                    getSpacesUseCase()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Best effort: the boxes still show, without the plans' names, as before.
                }
            }
    }
    // Everyone gets See plans; with no space of their own, Plans marks none as theirs.
    val seePlans: (() -> Unit)? = if (plansOn) ({ navigator.navigate(Screen.Plans) }) else null
    val adBanner: @Composable (String?) -> Unit = { spaceId -> CoachAdBanner(spaceId) }

    CompositionLocalProvider(
        LocalViewModelStoreOwner provides parentOwner,
        LocalOwnSpace provides ownSpace,
        LocalPlans provides plansResponse?.plans.orEmpty(),
        LocalSeePlans provides seePlans,
        LocalPlansEnabled provides plansOn,
        // The Free plan's banner, for the shared screens' ad slot (AdBanner).
        LocalAdBanner provides adBanner
    ) {
        NavDisplay(
            backStack = navigator.backStack,
            onBack = { navigator.popBackStack() },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(parentOwner)
            ),
            transitionSpec = { if (initialState.entries.lastOrNull()?.metadata?.containsKey(SPLASH_ENTRY) == true) fade else push },
            popTransitionSpec = { pop },
            predictivePopTransitionSpec = { pop },
            entryProvider = registry::entryFor
        )
    }
}

/** Every coach screen's content, and where each one navigates to. */
private fun coachScreens(navigator: AppNavigator, deepLinkRoute: String?): ScreenRegistry = screens {
    // Each home is the root of the back stack: back from it leaves the app.
    fun openAsRoot(screen: Screen) = navigator.navigate(screen) { popUpToRoot() }

    // A shared web link opens its screen over the coach's home, so Back from it goes home. A link to Home, or
    // to a screen this app doesn't have, opens Home.
    fun openDeepLink(route: String) {
        val screen = screenFromRoute(route)
        if (screen == null || screen == Screen.CoachHome || !handles(screen)) {
            openAsRoot(Screen.CoachHome)
        } else {
            navigator.openBackStack(listOf(Screen.CoachHome, screen))
        }
    }

    screen<Screen.Splash> {
        SplashScreen(
            // A web link (web only). A tapped notification's back stack comes from CoachSignedInHome.
            deepLinkRoute = deepLinkRoute,
            onNavigateToLogin = { openAsRoot(Screen.Login) },
            onNavigateToHome = ::openAsRoot,
            onNavigateToDeepLink = ::openDeepLink,
            onNavigateToBackStack = { navigator.openBackStack(it) }
        )
    }

    screen<Screen.Login> { entry ->
        val passwordResetEmail by entry.savedStateHandle.getStateFlow<String?>(KEY_PASSWORD_RESET_EMAIL, null).collectAsStateWithLifecycle()
        LoginScreen(
            passwordResetEmail = passwordResetEmail,
            onNavigateToRegister = { navigator.navigate(Screen.Register) },
            onSignedIn = ::openAsRoot,
            onNavigateToForgotPassword = { email -> navigator.navigate(Screen.ForgotPassword(email)) }
        )
    }

    screen<Screen.Register> {
        RegisterScreen(
            onNavigateBack = { navigator.popBackStack() },
            onNavigateToDashboard = { openAsRoot(Screen.CoachHome) }
        )
    }

    // Back to the home, which reloads: the new space's age group, or the one joined.
    fun backToHomeChanged() {
        navigator.previousBackStackEntry?.savedStateHandle?.set(KEY_CLUB_STRUCTURE_CHANGED, true)
        navigator.popBackStack()
    }

    // The age-group wizard: on Create, back to Home, which reloads with the new age groups marked "New" and says so.
    screen<Screen.AddAgeGroups> { entry ->
        val screen: Screen.AddAgeGroups = entry.toRoute()
        AddAgeGroupsScreen(
            spaceId = screen.spaceId,
            onClose = { navigator.popBackStack() },
            onCreated = { created ->
                if (!navigator.popBackStack<Screen.CoachHome>(inclusive = false)) openAsRoot(Screen.CoachHome)
                navigator.currentBackStackEntry?.savedStateHandle?.let { home ->
                    home[KEY_CLUB_STRUCTURE_CHANGED] = true
                    home[KEY_NEW_AGE_GROUPS] = created.ageGroupIds.joinToString(",")
                    home[KEY_NEW_TEAMS] = created.teams
                    home[KEY_CREST_SAVED] = created.crestSaved
                }
            }
        )
    }

    screen<Screen.JoinWithCode> {
        JoinWithCodeScreen(
            onNavigateBack = { navigator.popBackStack() },
            onJoined = ::backToHomeChanged
        )
    }

    // "O meu espaço": the owner's space, its opponents and settings. The screens opened from here reload it on return.
    screen<Screen.SpaceDetails> { entry ->
        val screen: Screen.SpaceDetails = entry.toRoute()
        val changed by entry.savedStateHandle.getStateFlow(KEY_CLUB_STRUCTURE_CHANGED, false).collectAsStateWithLifecycle()
        SpaceDetailsScreen(
            spaceId = screen.spaceId,
            onNavigateBack = { navigator.popBackStack() },
            onOpenAgeGroup = { ageGroupId -> navigator.navigate(Screen.AgeGroupDetails(ageGroupId)) },
            onEditAgeGroup = { ageGroupId -> navigator.navigate(Screen.EditAgeGroup(ageGroupId)) },
            onOpenOpponent = { opponentId -> navigator.navigate(Screen.OpponentDetails(opponentId)) },
            onOpenPlayer = { playerId -> navigator.navigate(Screen.ScoutedPlayer(playerId)) },
            onCreateOpponent = { name -> navigator.navigate(Screen.CreateOpponent(screen.spaceId, name = name)) },
            onSeePlans = { navigator.navigate(Screen.Plans) },
            // The space is gone: back to Home, which lists what's left.
            onSpaceDeleted = { openAsRoot(Screen.CoachHome) },
            refresh = changed,
            onRefreshed = { entry.savedStateHandle[KEY_CLUB_STRUCTURE_CHANGED] = false }
        )
    }

    screen<Screen.Plans> {
        PlansRoute(
            // Home lists the age groups the plan locks or frees; "O meu espaço" under Plans shows the plan's limits too, so
            // both reload when they come back.
            onPlanChanged = {
                navigator.backStack
                    .filter { entry -> entry.screen == Screen.CoachHome || entry.screen is Screen.SpaceDetails }
                    .forEach { entry -> entry.savedStateHandle.set(KEY_CLUB_STRUCTURE_CHANGED, true) }
            },
            onNavigateBack = { navigator.popBackStack() }
        )
    }

    screen<Screen.InviteStaff> { entry ->
        val screen: Screen.InviteStaff = entry.toRoute()
        InviteStaffScreen(
            ageGroupId = screen.ageGroupId,
            ageGroupName = screen.ageGroupName,
            spaceName = screen.spaceName,
            onNavigateBack = { navigator.popBackStack() }
        )
    }

    screen<Screen.CoachHome> { entry ->
        // Set by the screens opened from here (an age group created or edited, a team added...).
        val changed by entry.savedStateHandle.getStateFlow(KEY_CLUB_STRUCTURE_CHANGED, false).collectAsStateWithLifecycle()
        val newAgeGroups by entry.savedStateHandle.getStateFlow<String?>(KEY_NEW_AGE_GROUPS, null).collectAsStateWithLifecycle()
        val newTeams by entry.savedStateHandle.getStateFlow(KEY_NEW_TEAMS, 0).collectAsStateWithLifecycle()
        val crestSaved by entry.savedStateHandle.getStateFlow(KEY_CREST_SAVED, true).collectAsStateWithLifecycle()
        CoachHomeScreen(
            onSignedOut = { openAsRoot(Screen.Login) },
            onOpenAgeGroup = { ageGroupId -> navigator.navigate(Screen.AgeGroupDetails(ageGroupId)) },
            onOpenPlans = { navigator.navigate(Screen.Plans) },
            onCreateAgeGroups = { spaceId -> navigator.navigate(Screen.AddAgeGroups(spaceId)) },
            onJoinWithCode = { navigator.navigate(Screen.JoinWithCode) },
            onOpenMySpace = { spaceId -> navigator.navigate(Screen.SpaceDetails(spaceId)) },
            onOpenAccount = { navigator.navigate(Screen.Account) },
            newAgeGroupIds = newAgeGroups?.split(",")?.filter { it.isNotEmpty() }.orEmpty(),
            newTeams = newTeams,
            crestSaved = crestSaved,
            // Handed over once: not again after a rotation or a return to Home.
            onNewAgeGroupsShown = {
                entry.savedStateHandle[KEY_NEW_AGE_GROUPS] = null
                entry.savedStateHandle[KEY_NEW_TEAMS] = 0
                entry.savedStateHandle[KEY_CREST_SAVED] = true
            },
            refresh = changed,
            onRefreshed = { entry.savedStateHandle[KEY_CLUB_STRUCTURE_CHANGED] = false }
        )
    }

    // Account, Change email and Forgot password, as in the clubs app, with the photo.
    accountScreens(navigator)

    // From Account: deleted at once, then signed out, back to Sign in.
    screen<Screen.DeleteAccount> {
        DeleteAccountScreen(
            onNavigateBack = { navigator.popBackStack() },
            onDeleted = { openAsRoot(Screen.Login) }
        )
    }

    // The age group, team, player, opponent, match and stats screens, as in the clubs app. What the
    // coach app leaves out (training, seasons, club members) is its AppFeatures (CoachKoin).
    // No club roster: an age group's "Add players" creates them straight into it.
    sharedScreens(navigator, createPlayersInAgeGroup = true)
}
