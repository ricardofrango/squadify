package com.sportssoftw.squadcall.coach.data

import com.sportssoftw.squadcall.data.database.AgeGroupStaff
import com.sportssoftw.squadcall.data.database.AgeGroups
import com.sportssoftw.squadcall.data.database.ClubMembers
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.model.ClubRole
import com.sportssoftw.squadcall.util.toUuid
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll

/** A staff member leaving a space (REQUIREMENTS §5c, "Leave space"), on the coach server only. */
interface SpaceMembershipRepository {
    /**
     * Takes [userId] out of [spaceId]: their membership and their staff access to each of its age groups.
     * The owner can't leave their own space (ownership transfer comes later). Call inside a transaction.
     */
    suspend fun leave(userId: String, spaceId: String)

    /**
     * Takes [userId] off one age group; off the last one of its space, out of the space too. The owner can't
     * leave, nor can someone without staff access to it. Call inside a transaction.
     */
    suspend fun leaveAgeGroup(userId: String, ageGroupId: String)

    /** Whether [userId] has staff access to [ageGroupId] without owning its space. Call inside a transaction. */
    suspend fun canLeaveAgeGroup(userId: String, ageGroupId: String): Boolean
}

class ExposedSpaceMembershipRepository : SpaceMembershipRepository {
    override suspend fun leave(userId: String, spaceId: String) {
        val user = userId.toUuid()
        val space = spaceId.toUuid()
        val role = ClubMembers.selectAll().where { (ClubMembers.clubId eq space) and (ClubMembers.userId eq user) }
            .singleOrNull()?.get(ClubMembers.role) ?: throw ForbiddenException("You're not in this space")
        if (role == ClubRole.CLUB_ADMIN) throw ForbiddenException("The owner can't leave their space")
        val ageGroupIds = AgeGroups.selectAll().where { AgeGroups.clubId eq space }.map { it[AgeGroups.id] }
        AgeGroupStaff.deleteWhere { (AgeGroupStaff.userId eq user) and (AgeGroupStaff.ageGroupId inList ageGroupIds) }
        ClubMembers.deleteWhere { (ClubMembers.clubId eq space) and (ClubMembers.userId eq user) }
    }

    override suspend fun leaveAgeGroup(userId: String, ageGroupId: String) {
        val user = userId.toUuid()
        val ageGroup = ageGroupId.toUuid()
        val space = AgeGroups.selectAll().where { AgeGroups.id eq ageGroup }.singleOrNull()?.get(AgeGroups.clubId)
            ?: throw NotFoundException("Age group not found")
        val role = ClubMembers.selectAll().where { (ClubMembers.clubId eq space) and (ClubMembers.userId eq user) }
            .singleOrNull()?.get(ClubMembers.role) ?: throw ForbiddenException("You're not in this space")
        if (role == ClubRole.CLUB_ADMIN) throw ForbiddenException("The owner can't leave their space")
        val removed = AgeGroupStaff.deleteWhere { (AgeGroupStaff.userId eq user) and (AgeGroupStaff.ageGroupId eq ageGroup) }
        if (removed == 0) throw ForbiddenException("You're not staff on this age group")
        val ageGroupIds = AgeGroups.selectAll().where { AgeGroups.clubId eq space }.map { it[AgeGroups.id] }
        val stillOn = AgeGroupStaff.selectAll().where { (AgeGroupStaff.userId eq user) and (AgeGroupStaff.ageGroupId inList ageGroupIds) }.any()
        if (!stillOn) ClubMembers.deleteWhere { (ClubMembers.clubId eq space) and (ClubMembers.userId eq user) }
    }

    override suspend fun canLeaveAgeGroup(userId: String, ageGroupId: String): Boolean {
        val user = userId.toUuid()
        val ageGroup = ageGroupId.toUuid()
        val space = AgeGroups.selectAll().where { AgeGroups.id eq ageGroup }.singleOrNull()?.get(AgeGroups.clubId) ?: return false
        val role = ClubMembers.selectAll().where { (ClubMembers.clubId eq space) and (ClubMembers.userId eq user) }
            .singleOrNull()?.get(ClubMembers.role) ?: return false
        if (role == ClubRole.CLUB_ADMIN) return false
        return AgeGroupStaff.selectAll().where { (AgeGroupStaff.userId eq user) and (AgeGroupStaff.ageGroupId eq ageGroup) }.any()
    }
}
