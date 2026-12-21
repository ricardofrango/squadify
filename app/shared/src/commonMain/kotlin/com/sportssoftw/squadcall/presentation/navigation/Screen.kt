package com.sportssoftw.squadcall.presentation.navigation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Every entry below carries an explicit @SerialName: androidx.navigation's type-safe routes derive each
// screen's URL path from KSerializer.descriptor.serialName, which defaults to the class's fully-qualified
// name (e.g. "com.sportssoftw.squadcall.presentation.navigation.Screen.ClubDetails") when unset -- fine
// for Android/iOS/Desktop, where the route string is never user-visible, but the web target's browser
// address bar shows it verbatim (see WebDeepLinking.kt/TECHNICAL_DECISIONS.md). These names are also the
// deep-link contract: they end up in shared URLs and pasted into the address bar, so treat renaming one as
// a breaking change to any link already shared, not just a cosmetic rename.
@Serializable
sealed class Screen {
    @Serializable
    @SerialName("splash")
    data object Splash : Screen()

    @Serializable
    @SerialName("login")
    data object Login : Screen()

    @Serializable
    @SerialName("register")
    data object Register : Screen()

    // Forgot password; [email] is prefilled from what was typed on Login.
    @Serializable
    @SerialName("forgot-password")
    data class ForgotPassword(val email: String = "") : Screen()

    // Change email, from Account; [currentEmail] lets it say "this is already your email" up front.
    @Serializable
    @SerialName("change-email")
    data class ChangeEmail(val currentEmail: String = "") : Screen()

    @Serializable
    @SerialName("dashboard")
    data object Dashboard : Screen()

    @Serializable
    @SerialName("account")
    data object Account : Screen()

    // Delete account, from Account: the coach app only, for now (AppFeatures.accountDeletion).
    @Serializable
    @SerialName("delete-account")
    data object DeleteAccount : Screen()

    // Squadcall for Coaches (TECHNICAL_DECISIONS §72): the coach app's home (the coach's spaces), a space's
    // details, the age-group wizard, joining with a code, and inviting staff. Declared here with every other route so the back stack can
    // be saved and restored; their screens are in :app:coach.
    @Serializable
    @SerialName("space")
    data object CoachHome : Screen()

    // Joining someone's age group as staff with the code they shared.
    @Serializable
    @SerialName("join")
    data object JoinWithCode : Screen()

    // The coach app's "O meu espaço": the owner's space, its opponents and settings (☰ menu).
    @Serializable
    @SerialName("space-details")
    data class SpaceDetails(val spaceId: String) : Screen()

    // The coach app's age-group wizard, into the coach's own space ([spaceId]); null before they have one,
    // which the first age groups make.
    @Serializable
    @SerialName("add-age-groups")
    data class AddAgeGroups(val spaceId: String? = null) : Screen()

    // What each plan has, with the coach's own plan marked, both from the coach server: from the Plan card
    // in "O meu espaço" › Definições and every plan box's See plans (the coach app).
    @Serializable
    @SerialName("plans")
    data object Plans : Screen()

    // The owner's invite codes for one age group: create, share, withdraw. Opened from Age Group Details.
    @Serializable
    @SerialName("invite-staff")
    data class InviteStaff(val ageGroupId: String, val ageGroupName: String, val spaceName: String) : Screen()

    // isRootClub is true only when this is the single club a user with just one club is bounced to
    // straight from Dashboard (see DashboardViewModel.NavigateToOnlyClub) -- Dashboard is popped off
    // the back stack in that case, so ClubDetailsScreen hides its back button and centers the title
    // instead of pointing at a clubs list the user can no longer reach.
    @Serializable
    @SerialName("club")
    data class ClubDetails(val clubId: String, val isRootClub: Boolean = false) : Screen()

    @Serializable
    @SerialName("create-season")
    data class CreateSeason(val clubId: String, val clubName: String) : Screen()

    // Tabbed "Club Details" / "Permissions" (the latter empty for now -- see TECHNICAL_DECISIONS.md).
    // The screen loads the club itself from [clubId], so it needs nothing else from the caller.
    // The club's player list (from the More panel) -- its own screen, without Club details' bottom bar.
    @Serializable
    @SerialName("club-players")
    data class ClubPlayers(val clubId: String) : Screen()

    @Serializable
    @SerialName("edit-club")
    data class EditClub(val clubId: String) : Screen()

    // One club member (design 35), or one pending club invite: exactly one of [userId] / [inviteId] is set.
    @Serializable
    @SerialName("club-member")
    data class ClubMemberDetails(val clubId: String, val userId: String? = null, val inviteId: String? = null) : Screen()

    @Serializable
    @SerialName("create-age-groups")
    data class CreateAgeGroups(
        val clubId: String,
        val clubName: String,
        // SportType's .name -- Navigation-Compose's type-safe routes have no built-in NavType for enum
        // arguments (this crashed the whole app graph at startup: "could not find any NavType for
        // argument sport ... typeMap received was {}"), so it travels as a String and is converted back
        // with SportType.valueOf() at the composable<Screen.CreateAgeGroups> destination.
        val sport: String,
        // Optional pre-selection for the screen's own season picker: set when the caller already knows
        // which season is meant (a specific season's "no age groups" empty state), null from the
        // ambiguous overflow-menu entry so the user has to pick one explicitly. The screen loads the
        // club's seasons itself and resolves the name / end year (for AgeGroupDefaults.inferredName)
        // from the picked one.
        val initialSeasonId: String? = null
    ) : Screen()

    // sport is SportType's .name -- see CreateAgeGroups' doc above for why this isn't the enum itself.
    @Serializable
    @SerialName("create-teams")
    // [initialAgeGroupId] preselects the age group (and its season) -- a coach's "Create team" from the
    // More panel is scoped to the age group they picked.
    data class CreateTeams(val clubId: String, val clubName: String, val sport: String, val initialAgeGroupId: String? = null) : Screen()

    // The screen has its own age-group picker; [initialAgeGroupId] just pre-selects it when the caller
    // already knows which one (e.g. from the age-group detail screen). [clubName] is carried only so
    // the "New player" shortcut can push CreatePlayers, which shows it in its header.
    @Serializable
    @SerialName("add-players-to-age-group")
    data class AddPlayersToAgeGroup(
        val clubId: String,
        val clubName: String,
        val initialAgeGroupId: String? = null
    ) : Screen()

    // ageGroupId: set when reached from an age group's own "Add players" screen ("+ Add new player"),
    // so the coach of specifically that age group -- not just a club admin/coordinator -- is
    // authorized to create these players server-side. Null from the standalone club-roster entry
    // points (Club Details' "Add players to club"), which stay coordinator-only.
    // [addToAgeGroup] (the coach app, from the age group's "Add players"): the new players go straight
    // into that age group, and the birth date can't be before 1 January of [oldestBirthYear], its oldest
    // birth year.
    @Serializable
    @SerialName("create-players")
    data class CreatePlayers(
        val clubId: String,
        val clubName: String,
        val ageGroupId: String? = null,
        val addToAgeGroup: Boolean = false,
        val oldestBirthYear: Int? = null
    ) : Screen()

    // Registers a brand-new person to the club (by email -- see AddClubMembersRequest): an existing
    // account is added as a member immediately, an unknown email gets an invite. This is how a
    // not-yet-a-member coach/staff gets into the club in the first place; AddStaffToAgeGroup then
    // assigns an existing member to a specific age group.
    @Serializable
    @SerialName("create-staff")
    data class CreateStaff(val clubId: String, val clubName: String) : Screen()

    // Assigns an existing club member as an age group's coach/staff. The screen has its own
    // age-group picker; [initialAgeGroupId] just pre-selects it, same as AddPlayersToAgeGroup.
    @Serializable
    @SerialName("add-staff-to-age-group")
    data class AddStaffToAgeGroup(
        val clubId: String,
        val clubName: String,
        val initialAgeGroupId: String? = null
    ) : Screen()

    @Serializable
    @SerialName("age-group")
    data class AgeGroupDetails(val ageGroupId: String) : Screen()

    @Serializable
    @SerialName("team")
    data class TeamDetails(val teamId: String) : Screen()

    // Full stats (every player's stats in one table): exactly one of [teamId] / [ageGroupId].
    @Serializable
    @SerialName("full-stats")
    data class FullStats(val teamId: String? = null, val ageGroupId: String? = null) : Screen()

    @Serializable
    @SerialName("edit-age-group")
    data class EditAgeGroup(val ageGroupId: String) : Screen()

    @Serializable
    @SerialName("edit-team")
    data class EditTeam(val teamId: String) : Screen()

    // Schedule one fixture. Exactly one of [ageGroupId] / [teamId] is set: from an age group the
    // team is picked on the screen; from a team it's fixed. The screen loads the club / season /
    // teams context from whichever id it's given.
    @Serializable
    @SerialName("create-match")
    data class CreateMatch(
        val ageGroupId: String? = null,
        val teamId: String? = null
    ) : Screen()

    // The club's opponents (design 38). [select]: picked from Schedule match, which gets the choice back
    // (with [ageGroupId] for a coach of that age group, and the current pick checked); otherwise browsed
    // from the More panel.
    @Serializable
    @SerialName("opponents")
    data class Opponents(
        val clubId: String,
        val select: Boolean = false,
        val ageGroupId: String? = null,
        val selectedOpponentId: String? = null
    ) : Screen()

    // Create opponent, from the Opponents list. [name] prefills Name (a search that found nothing).
    // [select]: opened while picking for Schedule match, which then gets the new opponent straight back.
    @Serializable
    @SerialName("create-opponent")
    data class CreateOpponent(
        val clubId: String,
        val ageGroupId: String? = null,
        val name: String = "",
        val select: Boolean = false
    ) : Screen()

    @Serializable
    @SerialName("opponent")
    data class OpponentDetails(val opponentId: String) : Screen()

    @Serializable
    @SerialName("edit-opponent")
    data class EditOpponent(val opponentId: String) : Screen()

    // Training plans (design 40): an age group's season plan, and its editor.
    @Serializable
    @SerialName("season-plan")
    data class SeasonPlan(val ageGroupId: String) : Screen()

    @Serializable
    @SerialName("edit-season-plan")
    data class EditSeasonPlan(val ageGroupId: String) : Screen()

    // A month plan; [month] is its 1st day, ISO ("2026-10-01").
    @Serializable
    @SerialName("month-plan")
    data class MonthPlan(val ageGroupId: String, val month: String) : Screen()

    @Serializable
    @SerialName("edit-month-plan")
    data class EditMonthPlan(val ageGroupId: String, val month: String) : Screen()

    // A week plan; [monday] is the week's Monday, ISO.
    @Serializable
    @SerialName("week-plan")
    data class WeekPlan(val ageGroupId: String, val monday: String) : Screen()

    @Serializable
    @SerialName("edit-week-plan")
    data class EditWeekPlan(val ageGroupId: String, val monday: String) : Screen()

    // Create an age group's training sessions in bulk (design 39c/d).
    @Serializable
    @SerialName("create-training-sessions")
    data class CreateTrainingSessions(val ageGroupId: String) : Screen()

    // One training session (design 39f).
    @Serializable
    @SerialName("training-session")
    data class TrainingSession(val sessionId: String) : Screen()

    // Add one session ([date] ISO, preselected from the calendar) or edit [sessionId] (design 39e).
    @Serializable
    @SerialName("edit-training-session")
    data class EditTrainingSession(val ageGroupId: String, val sessionId: String? = null, val date: String? = null) : Screen()

    // Add exercises to a session from its age group's library (design 39h).
    @Serializable
    @SerialName("exercise-library")
    data class ExerciseLibrary(val sessionId: String) : Screen()

    // Draw an exercise and fill in its details: a new one for the session, or [exerciseId] from its library.
    @Serializable
    @SerialName("exercise-designer")
    data class ExerciseDesigner(val sessionId: String, val exerciseId: String? = null) : Screen()

    // One exercise's drawing, played, and its details; opened from [sessionId] or from its library.
    @Serializable
    @SerialName("exercise")
    data class ExerciseDetails(val sessionId: String, val exerciseId: String) : Screen()

    // Rate players after a training session (design 39g).
    @Serializable
    @SerialName("rate-training")
    data class RateTraining(val sessionId: String) : Screen()

    @Serializable
    @SerialName("match")
    data class MatchDetails(val matchId: String) : Screen()

    // Picking a game's call-up, with each player's ranking (opened from the game screen).
    @Serializable
    @SerialName("call-up")
    data class CallUp(val matchId: String) : Screen()

    // The live match console: pre-kickoff line-up, live squad/events, full-time summary.
    @Serializable
    @SerialName("live-match")
    data class LiveMatch(val matchId: String) : Screen()

    // The post-match report of a FINISHED match. `edit` opens the editor straight away (Fill in
    // report / Edit); otherwise it opens the read view.
    @Serializable
    @SerialName("match-report")
    data class MatchReport(val matchId: String, val edit: Boolean = false) : Screen()

    // An opponent's scouted player, read-only: opened from the pre-match list's players to watch.
    @Serializable
    @SerialName("scouted-player")
    data class ScoutedPlayer(val playerId: String) : Screen()

    /** The club's referenced players (Adversários › Jogadores), from the clubs app's More menu. */
    @Serializable
    @SerialName("referenced-players")
    data class ReferencedPlayers(val clubId: String) : Screen()

    // A match's record after the game: a finished game's goals and cards corrected, or the result of
    // one not followed live entered (TECHNICAL_DECISIONS §70).
    @Serializable
    @SerialName("match-record")
    data class MatchRecord(val matchId: String) : Screen()

    @Serializable
    @SerialName("player")
    data class PlayerDetails(
        val playerId: String,
        // Opened from Team Details' leaders (design 31f): the team's season and the stats filter
        // (a StatsFilter name) carry over. Null means the player's current season / All.
        val seasonId: String? = null,
        val statsFilter: String? = null
    ) : Screen()

    @Serializable
    @SerialName("edit-player")
    data class EditPlayer(val playerId: String) : Screen()
}
