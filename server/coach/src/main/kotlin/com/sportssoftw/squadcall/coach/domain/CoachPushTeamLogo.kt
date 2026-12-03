package com.sportssoftw.squadcall.coach.domain

import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.ClubRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.domain.usecase.GetPublicClubLogoUseCase
import com.sportssoftw.squadcall.domain.usecase.PublicImageLinks
import com.sportssoftw.squadcall.model.PushLink

/**
 * Our side's picture in a coach-server notification (TECHNICAL_DECISIONS §57): the crest of the age group
 * the push is about, found through its team or match when the link doesn't name it; without one, the
 * space's logo; else none (the app then shows initials).
 */
class CoachPushTeamLogo(
    private val ageGroupRepository: AgeGroupRepository,
    private val teamRepository: TeamRepository,
    private val matchRepository: MatchRepository,
    private val clubRepository: ClubRepository,
    private val transactionManager: TransactionManager,
    private val publicImageLinks: PublicImageLinks,
    private val publicBaseUrl: String?
) {
    suspend operator fun invoke(link: PushLink): String? = transactionManager.runInTransaction {
        val teamId = link.teamId ?: link.matchId?.let { matchRepository.getMatchById(it)?.teamId }
        val ageGroupId = link.ageGroupId ?: teamId?.let { teamRepository.getTeamById(it)?.ageGroupId }
        val crest = ageGroupId?.let { id -> ageGroupRepository.getAgeGroupById(id)?.let { publicImageLinks.ageGroupLogo(id, it.logoUrl) } }
        crest ?: GetPublicClubLogoUseCase.publicUrl(publicBaseUrl, link.clubId, clubRepository.getClubById(link.clubId)?.logoUrl)
    }
}
