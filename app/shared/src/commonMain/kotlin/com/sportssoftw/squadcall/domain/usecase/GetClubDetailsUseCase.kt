package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.*
import com.sportssoftw.squadcall.model.*

data class ClubDetails(
    val club: Club,
    val teams: List<Team>,
    val seasons: List<Season>,
    val ageGroups: List<AgeGroup>,
    // Whether the current user is allowed to create a season/age group in this club
    // (CLUB_ADMIN/COORDINATOR/platform admin) -- lets the UI tell an admin "nothing here yet, create
    // one" apart from a plain member's "nothing here yet" when `seasons`/`ageGroups` is empty. See
    // PROCESS_FLOWS.md §3.3.
    val canEditClub: Boolean,
    // The viewer, for the "More" panel (design 37) -- see ClubDetailsResponse.
    val viewerRole: ClubRole? = null,
    val viewerAgeGroups: List<ViewerAgeGroup> = emptyList(),
    val createTeamAgeGroupIds: List<String> = emptyList(),
    val createPlayersAgeGroupIds: List<String> = emptyList(),
    // May disable and reactivate players (the club-level MANAGE_PLAYER_STATUS setting).
    val canManagePlayerStatus: Boolean = false,
    // How many players each age group's pool holds, by age group id (the players themselves load a
    // page at a time, on the Players screen).
    val ageGroupPlayerCounts: Map<String, Int> = emptyMap(),
)

class GetClubDetailsUseCase(
    private val clubRepository: ClubRepository,
    private val teamRepository: TeamRepository,
    private val seasonRepository: SeasonRepository,
    private val ageGroupRepository: AgeGroupRepository
) {
    suspend operator fun invoke(clubId: String): ClubDetails = build(
        clubRepository.getClubById(clubId),
        teamRepository.getTeams(clubId),
        seasonRepository.getSeasons(clubId),
        ageGroupRepository.getAgeGroups(clubId)
    )

    /** The club as the app last kept it (TECHNICAL_DECISIONS §95), to show while [invoke] reads the fresh one; null unless every part is kept. */
    suspend fun stored(clubId: String): ClubDetails? = build(
        clubRepository.storedClubById(clubId) ?: return null,
        teamRepository.storedTeams(clubId) ?: return null,
        seasonRepository.storedSeasons(clubId) ?: return null,
        ageGroupRepository.storedAgeGroups(clubId) ?: return null
    )

    private fun build(
        clubDetailsResponse: ClubDetailsResponse,
        teams: List<Team>,
        seasons: List<Season>,
        ageGroups: List<AgeGroup>
    ): ClubDetails {
        return ClubDetails(
            club = clubDetailsResponse.club,
            teams = teams,
            seasons = seasons,
            ageGroups = ageGroups,
            canEditClub = clubDetailsResponse.canEditClub,
            viewerRole = clubDetailsResponse.viewerRole,
            viewerAgeGroups = clubDetailsResponse.viewerAgeGroups,
            createTeamAgeGroupIds = clubDetailsResponse.createTeamAgeGroupIds,
            createPlayersAgeGroupIds = clubDetailsResponse.createPlayersAgeGroupIds,
            canManagePlayerStatus = clubDetailsResponse.canManagePlayerStatus,
            ageGroupPlayerCounts = clubDetailsResponse.ageGroupPlayerCounts,
        )
    }
}
