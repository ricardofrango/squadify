package com.sportssoftw.squadcall.di

import com.sportssoftw.squadcall.domain.repository.AgeGroupImportRepository
import com.sportssoftw.squadcall.domain.repository.FeatureFlagsRepository
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.data.remote.FeatureFlagsRepositoryImpl
import com.sportssoftw.squadcall.domain.config.FeatureFlagsStore
import com.sportssoftw.squadcall.domain.config.FeatureFlagsKeeper
import com.sportssoftw.squadcall.data.local.SettingsFeatureFlagsKeeper
import com.sportssoftw.squadcall.data.cache.ResponseCache
import com.sportssoftw.squadcall.data.remote.AgeGroupImportRepositoryImpl
import io.ktor.http.HttpHeaders
import io.ktor.client.request.header
import androidx.compose.ui.text.intl.Locale
import com.sportssoftw.squadcall.data.local.SessionRepositoryImpl
import com.sportssoftw.squadcall.data.local.UiPreferencesRepositoryImpl
import com.sportssoftw.squadcall.data.remote.*
import com.sportssoftw.squadcall.domain.config.AppConfig
import com.sportssoftw.squadcall.model.APP_BUILD_HEADER
import com.sportssoftw.squadcall.model.APP_PLATFORM_HEADER
import com.sportssoftw.squadcall.domain.repository.*
import com.sportssoftw.squadcall.domain.service.NoOpPushTokenProvider
import com.sportssoftw.squadcall.domain.service.PushTokenProvider
import com.sportssoftw.squadcall.domain.service.SessionEventBus
import com.sportssoftw.squadcall.domain.usecase.*
import com.sportssoftw.squadcall.presentation.ui.account.AccountViewModel
import com.sportssoftw.squadcall.presentation.ui.opponentplayer.OpponentPlayerDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.opponents.OpponentPlayersViewModel
import com.sportssoftw.squadcall.presentation.ui.referencedplayers.ReferencedPlayersViewModel
import com.sportssoftw.squadcall.presentation.ui.opponents.OpponentDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.opponents.OpponentFormViewModel
import com.sportssoftw.squadcall.presentation.ui.opponents.OpponentsViewModel
import com.sportssoftw.squadcall.presentation.ui.training.CreateSessionsViewModel
import com.sportssoftw.squadcall.presentation.ui.training.SessionDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.training.SessionEditViewModel
import com.sportssoftw.squadcall.presentation.ui.training.ExerciseLibraryViewModel
import com.sportssoftw.squadcall.presentation.ui.training.ExerciseDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.training.designer.ExerciseDesignerViewModel
import com.sportssoftw.squadcall.presentation.ui.training.RatePlayersViewModel
import com.sportssoftw.squadcall.presentation.ui.training.PlanEditViewModel
import com.sportssoftw.squadcall.presentation.ui.training.TrainingPlansViewModel
import com.sportssoftw.squadcall.presentation.ui.createagegroups.CreateAgeGroupsViewModel
import com.sportssoftw.squadcall.presentation.ui.createteams.CreateTeamsViewModel
import com.sportssoftw.squadcall.presentation.ui.editteam.EditTeamViewModel
import com.sportssoftw.squadcall.presentation.ui.editagegroup.EditAgeGroupViewModel
import com.sportssoftw.squadcall.presentation.ui.addplayerstoagegroup.AddPlayersToAgeGroupViewModel
import com.sportssoftw.squadcall.presentation.ui.createplayers.CreatePlayersViewModel
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.teamdetails.TeamDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.callup.CallUpViewModel
import com.sportssoftw.squadcall.presentation.ui.fullstats.FullStatsViewModel
import com.sportssoftw.squadcall.presentation.ui.creatematch.CreateMatchViewModel
import com.sportssoftw.squadcall.presentation.ui.matchdetails.MatchDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.matchreport.MatchReportViewModel
import com.sportssoftw.squadcall.presentation.ui.matchrecord.MatchRecordViewModel
import com.sportssoftw.squadcall.presentation.ui.livematch.LiveMatchViewModel
import com.sportssoftw.squadcall.presentation.ui.playerdetails.PlayerDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.editplayer.EditPlayerViewModel
import com.sportssoftw.squadcall.presentation.ui.theme.ClubThemeStore
import com.sportssoftw.squadcall.presentation.ui.login.LoginViewModel
import com.sportssoftw.squadcall.presentation.ui.forgotpassword.ForgotPasswordViewModel
import com.sportssoftw.squadcall.presentation.ui.changeemail.ChangeEmailViewModel
import com.sportssoftw.squadcall.presentation.ui.register.RegisterViewModel
import com.sportssoftw.squadcall.presentation.navigation.PushLinkInbox
import com.sportssoftw.squadcall.presentation.ui.splash.SplashViewModel
import com.russhwolf.settings.Settings
import com.sportssoftw.squadcall.data.local.SettingsCacheStorage
import com.sportssoftw.squadcall.data.remote.trackServerClock
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.compose.viewmodel.dsl.viewModelOf
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module

val publicHttpClientQualifier = named("publicHttpClient")

val dataModule = module {
    // No auth of any kind -- used only by AuthRepositoryImpl (login/register/the raw refresh call).
    // Keeping this entirely separate from the authenticated client below means a bad-login 401 (same
    // AUTH_001 code the server uses for an expired/invalid JWT -- see Application.kt) can never be
    // mistaken for a dead session and force-logout the user while they're still on the Login screen.
    single(publicHttpClientQualifier) {
        val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            isLenient = true
        }
        // Debug builds only: every request and response, headers and bodies included (the bearer token
        // among them), is printed. A release build logs nothing.
        val appConfig = get<AppConfig>()
        val logHttp = appConfig.isDebug
        HttpClient {
            install(ContentNegotiation) {
                json(json)
            }
            if (logHttp) {
                install(Logging) {
                    logger = object : Logger {
                        override fun log(message: String) {
                            println("HTTP Client: $message")
                        }
                    }
                    level = LogLevel.ALL
                }
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 15000
                socketTimeoutMillis = 15000
            }
            // Live match updates (LiveMatchUpdate) -- see MatchRepositoryImpl.observeLiveMatch.
            install(WebSockets) {
                contentConverter = KotlinxWebsocketSerializationConverter(json)
            }
            defaultRequest {
                contentType(ContentType.Application.Json)
                // The app's language ("pt", "en"), read on every request so it follows a change: the
                // servers write their emails (and the coach server its plans' features) in it.
                header(HttpHeaders.AcceptLanguage, Locale.current.language)
                // The app and its build, so the server can refuse an old build (TECHNICAL_DECISIONS §85).
                appConfig.platform?.let { header(APP_PLATFORM_HEADER, it) }
                appConfig.buildNumber?.let { header(APP_BUILD_HEADER, it.toString()) }
            }
            mapNetworkErrors(onUpdateRequired = { get<FeatureFlagsStore>().reportUpdateRequired() })
            // The authenticated client is derived from this one, so it keeps this too.
            trackServerClock()
        }
    }

    // Every other repository's client -- see createAuthenticatedHttpClient's own doc comment for what
    // it does and why it's a standalone function rather than being inlined here.
    single<HttpClient> {
        createAuthenticatedHttpClient(
            publicClient = get(publicHttpClientQualifier),
            baseUrl = get<AppConfig>().baseUrl,
            sessionRepository = get(),
            sessionEventBus = get(),
            responseCache = get()
        )
    }
    // The reads kept for the signed-in user, for the periods the server's feature flags give (§83).
    single { ResponseCache(get(), flags = { get<FeatureFlagsStore>().flags.value }, storage = SettingsCacheStorage(get())) }

    single<Settings> { Settings() }
    single { SessionEventBus() }
    single { ClubThemeStore() }
    single { PushLinkInbox() }
    single<AuthRepository> { AuthRepositoryImpl(get(publicHttpClientQualifier), get()) }
    single<ClubRepository> { ClubRepositoryImpl(get(), get()) }
    single<AgeGroupImportRepository> { AgeGroupImportRepositoryImpl(get(), get()) }
    single<FeatureFlagsRepository> { FeatureFlagsRepositoryImpl(get(), get()) }
    single<FeatureFlagsKeeper> { SettingsFeatureFlagsKeeper(get()) }
    single { FeatureFlagsStore(get(), get()) }
    single<TeamRepository> { TeamRepositoryImpl(get(), get()) }
    single<PlayerRepository> { PlayerRepositoryImpl(get(), get()) }
    single<AgeGroupPlayerRepository> { AgeGroupPlayerRepositoryImpl(get(), get()) }
    single<SeasonRepository> { SeasonRepositoryImpl(get(), get()) }
    single<AgeGroupRepository> { AgeGroupRepositoryImpl(get(), get()) }
    single<MatchRepository> { MatchRepositoryImpl(get(), get(), get()) }
    single<OpponentPlayerRepository> { OpponentPlayerRepositoryImpl(get(), get()) }
    single<OpponentRepository> { OpponentRepositoryImpl(get(), get()) }
    single<TrainingPlanRepository> { TrainingPlanRepositoryImpl(get(), get()) }
    single<TrainingSessionRepository> { TrainingSessionRepositoryImpl(get(), get()) }
    single<UserRepository> { UserRepositoryImpl(get(), get()) }
    single<SessionRepository> { SessionRepositoryImpl(get()) }
    single<UiPreferencesRepository> { UiPreferencesRepositoryImpl(get()) }
    single<FcmTokenRepository> { FcmTokenRepositoryImpl(get(), get()) }
}

val domainModule = module {
    factory { LoginUseCase(get(), get(), get()) }
    factory { RegisterUseCase(get()) }
    factory { RequestPasswordResetUseCase(get()) }
    factory { ResetPasswordUseCase(get()) }
    factory { RequestEmailChangeUseCase(get()) }
    factory { ConfirmEmailChangeUseCase(get(), get()) }
    factory { CheckAndRefreshSessionUseCase(get(), get()) }
    factory { GetClubsUseCase(get()) }
    factory { LogoutUseCase(get(), get(), get()) }
    factory { GetCurrentUserUseCase(get()) }
    factory { UpdateProfileUseCase(get()) }
    factory { ChangePasswordUseCase(get()) }
    factory { RegisterFcmTokenUseCase(get()) }
    factory { RemoveFcmTokenUseCase(get(), get()) }
    factory { RegisterCurrentFcmTokenUseCase(get(), get(), get(), get()) }
    factory { GetClubDetailsUseCase(get(), get(), get(), get()) }
    factory { GetClubUseCase(get()) }
    factory { UpdateClubUseCase(get()) }
    factory { UploadClubLogoUseCase(get()) }
    factory { DeleteClubLogoUseCase(get()) }
    factory { GetClubPermissionsUseCase(get()) }
    factory { UpdateClubPermissionsUseCase(get()) }
    factory { GetClubHomeUseCase(get()) }
    factory { GetTeamDetailsUseCase(get()) }
    factory { GetTeamOverviewUseCase(get()) }
    factory { GetTeamSeasonRecordUseCase(get()) }
    factory { GetPlayerDetailsUseCase(get()) }
    factory { GetPlayerSeasonStatsUseCase(get()) }
    factory { GetSeasonsUseCase(get()) }
    factory { GetAgeGroupsUseCase(get()) }
    factory { GetAgeGroupDetailsUseCase(get()) }
    factory { GetAgeGroupHomeUseCase(get()) }
    factory { GetAgeGroupOverviewUseCase(get()) }
    factory { GetAgeGroupSeasonRecordUseCase(get()) }
    factory { GetFullStatsUseCase(get(), get()) }
    factory { CreateSeasonUseCase(get()) }
    factory { CreateAgeGroupsUseCase(get()) }
    factory { UpdateAgeGroupUseCase(get()) }
    factory { DeleteAgeGroupUseCase(get()) }
    factory { CreateTeamsUseCase(get()) }
    factory { UpdateTeamUseCase(get()) }
    factory { DeleteTeamUseCase(get()) }
    factory { GetEligiblePlayersForAgeGroupUseCase(get()) }
    factory { AddPlayersToAgeGroupUseCase(get()) }
    factory { RemovePlayerFromAgeGroupUseCase(get()) }
    factory { DisablePlayerUseCase(get()) }
    factory { ReactivatePlayerUseCase(get()) }
    factory { CreatePlayersUseCase(get()) }
    factory { UpdatePlayerUseCase(get()) }
    factory { GetOpponentsUseCase(get()) }
    factory { GetOpponentListUseCase(get()) }
    factory { GetTrainingPlansUseCase(get()) }
    factory { GetTrainingSessionsUseCase(get()) }
    factory { GetTrainingSessionUseCase(get()) }
    factory { CreateTrainingSessionsUseCase(get()) }
    factory { SaveTrainingSessionUseCase(get()) }
    factory { ChangeTrainingSessionUseCase(get()) }
    factory { TrainingExercisesUseCase(get()) }
    factory { TrainingRatingsUseCase(get()) }
    factory { TrainingStatsUseCase(get()) }
    factory { SaveTrainingPlanUseCase(get()) }
    factory { GetOpponentDetailsUseCase(get()) }
    factory { CreateOpponentUseCase(get()) }
    factory { UpdateOpponentUseCase(get()) }
    factory { DeleteOpponentUseCase(get()) }
    factory { UploadOpponentLogoUseCase(get()) }
    factory { DeleteOpponentLogoUseCase(get()) }
    factory { UploadAgeGroupLogoUseCase(get()) }
    factory { DeleteAgeGroupLogoUseCase(get()) }
    factory { UploadUserAvatarUseCase(get()) }
    factory { DeleteUserAvatarUseCase(get()) }
    factory { UploadPlayerPhotoUseCase(get()) }
    factory { DeletePlayerPhotoUseCase(get()) }
    factory { CreateMatchUseCase(get()) }
    factory { GetMatchesUseCase(get()) }
    factory { GetClubPlayersUseCase(get()) }
    factory { GetMatchDetailsUseCase(get()) }
    factory { ViewMatchDetailsUseCase(get()) }
    factory { UpdateMatchUseCase(get()) }
    factory { DeleteMatchUseCase(get()) }
    factory { GetMatchReportUseCase(get()) }
    factory { SaveMatchReportUseCase(get()) }
    factory { SaveMatchRecordUseCase(get()) }
    factory { MoveSubstitutionUseCase(get()) }
    factory { EditMatchEventUseCase(get()) }
    factory { UpdateMatchStatusUseCase(get()) }
    factory { StartMatchUseCase(get()) }
    factory { SetMatchLineupUseCase(get()) }
    factory { PauseMatchUseCase(get()) }
    factory { TakeOverLiveMatchUseCase(get()) }
    factory { ResumeMatchUseCase(get()) }
    factory { SetMatchMinuteUseCase(get()) }
    factory { ManageCallUpsUseCase(get()) }
    factory { GetMatchEventsUseCase(get()) }
    factory { GetMatchScoreUseCase(get()) }
    factory { AddMatchEventUseCase(get()) }
    factory { DeleteMatchEventUseCase(get()) }
    factory { ObserveLiveMatchUseCase(get()) }
    factory { ObserveClubMatchesUseCase(get()) }
    factory { GetClubMembersUseCase(get()) }
    factory { GetAgeGroupStaffUseCase(get()) }
    factory { AddStaffToAgeGroupUseCase(get()) }
    factory { RemoveStaffFromAgeGroupUseCase(get()) }
    factory { LeaveAgeGroupUseCase(get()) }
    factory { AddClubMembersUseCase(get()) }
    factory { GetClubMembersOverviewUseCase(get()) }
    factory { UpdateClubMemberRoleUseCase(get()) }
    factory { ResendClubInviteUseCase(get()) }
    factory { CancelClubInviteUseCase(get()) }
    factory { RemoveClubMemberUseCase(get()) }
}

val presentationModule = module {
    viewModelOf(::LoginViewModel)
    viewModelOf(::ForgotPasswordViewModel)
    viewModelOf(::ChangeEmailViewModel)
    viewModelOf(::RegisterViewModel)
    viewModelOf(::SplashViewModel)
    viewModelOf(::AccountViewModel)
    viewModelOf(::OpponentsViewModel)
    viewModelOf(::OpponentFormViewModel)
    viewModelOf(::OpponentDetailsViewModel)
    viewModelOf(::OpponentPlayerDetailsViewModel)
    viewModelOf(::OpponentPlayersViewModel)
    viewModelOf(::ReferencedPlayersViewModel)
    viewModelOf(::TrainingPlansViewModel)
    viewModelOf(::PlanEditViewModel)
    viewModelOf(::CreateSessionsViewModel)
    viewModelOf(::SessionDetailsViewModel)
    viewModelOf(::SessionEditViewModel)
    viewModelOf(::ExerciseLibraryViewModel)
    viewModelOf(::ExerciseDesignerViewModel)
    viewModelOf(::ExerciseDetailsViewModel)
    viewModelOf(::RatePlayersViewModel)
    viewModelOf(::CreateAgeGroupsViewModel)
    viewModelOf(::CreateTeamsViewModel)
    viewModelOf(::EditTeamViewModel)
    viewModelOf(::EditAgeGroupViewModel)
    viewModelOf(::AddPlayersToAgeGroupViewModel)
    viewModelOf(::CreatePlayersViewModel)
    viewModelOf(::AgeGroupDetailsViewModel)
    viewModelOf(::TeamDetailsViewModel)
    viewModelOf(::FullStatsViewModel)
    viewModelOf(::CreateMatchViewModel)
    viewModelOf(::MatchDetailsViewModel)
    // The clock keeps its default (today from the system): Koin has no Clock to give.
    viewModel { CallUpViewModel(get(), get(), get()) }
    viewModelOf(::MatchReportViewModel)
    viewModelOf(::MatchRecordViewModel)
    viewModelOf(::LiveMatchViewModel)
    viewModelOf(::PlayerDetailsViewModel)
    viewModelOf(::EditPlayerViewModel)
}

/**
 * Starts Koin with the shared modules plus [appModules], an app's own (the clubs app's `clubsModule`).
 * Each app's entry calls it through its own `initKoin` (TECHNICAL_DECISIONS §72).
 *
 * [appConfig] is provided by each platform's own entry point (Android's SquadcallApplication, Desktop's
 * main(), the web client's main()), constructed from whatever mechanism that platform uses to select an
 * environment (Android product flavors, a Gradle property for Desktop/Web) -- see
 * TECHNICAL_DECISIONS.md's "Environment-Based App Config" section.
 *
 * [pushTokenProvider] defaults to [NoOpPushTokenProvider] -- only Android's entry point overrides it
 * with a real, Firebase-backed implementation for now (see the push-notifications section of
 * TECHNICAL_DECISIONS.md); every other platform needs no change at all to pick up the default.
 */
fun startSquadcallKoin(
    appConfig: AppConfig,
    pushTokenProvider: PushTokenProvider = NoOpPushTokenProvider,
    appModules: List<Module> = emptyList(),
    appDeclaration: KoinAppDeclaration = {}
) =
    startKoin {
        appDeclaration()
        modules(
            listOf(
                module {
                    single<AppConfig> { appConfig }
                    single<PushTokenProvider> { pushTokenProvider }
                },
                dataModule, domainModule, presentationModule
            ) + appModules
        )
    }
