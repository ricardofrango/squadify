package com.sportssoftw.squadcall.coach.routes

import com.sportssoftw.squadcall.coach.data.SpaceMembershipRepository
import com.sportssoftw.squadcall.coach.domain.CoachPlans
import com.sportssoftw.squadcall.coach.domain.CoachSeasons
import com.sportssoftw.squadcall.coach.domain.LeaveAgeGroupUseCase
import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.domain.usecase.AddPlayersToAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.CreateAgeGroupsUseCase
import com.sportssoftw.squadcall.domain.usecase.CreateOpponentUseCase
import com.sportssoftw.squadcall.domain.usecase.CreatePlayersUseCase
import com.sportssoftw.squadcall.domain.usecase.CreateTeamUseCase
import com.sportssoftw.squadcall.domain.usecase.CreateTeamsUseCase
import com.sportssoftw.squadcall.domain.usecase.DeleteTeamUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupOpenItemsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupOverviewUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupPlayersByClubUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetEligiblePlayersForAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.GetOpponentDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetOpponentListUseCase
import com.sportssoftw.squadcall.domain.usecase.GetOpponentsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetPlayerUseCase
import com.sportssoftw.squadcall.domain.usecase.GetPlayersUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTeamDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTeamPlayersUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTeamsUseCase
import com.sportssoftw.squadcall.domain.usecase.RemovePlayerFromAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdateAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.DeleteOpponentUseCase
import com.sportssoftw.squadcall.domain.usecase.DeleteAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdateOpponentUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdatePlayerUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdateTeamUseCase
import com.sportssoftw.squadcall.model.AddPlayersToAgeGroupRequest
import com.sportssoftw.squadcall.model.CreateAgeGroupsRequest
import com.sportssoftw.squadcall.model.CreateOpponentRequest
import com.sportssoftw.squadcall.model.CreatePlayersRequest
import com.sportssoftw.squadcall.model.CreateTeamRequest
import com.sportssoftw.squadcall.model.CreateTeamsRequest
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.ErrorResponse
import com.sportssoftw.squadcall.model.LeaveAgeGroupRequest
import com.sportssoftw.squadcall.model.Paging
import com.sportssoftw.squadcall.model.UpdateAgeGroupRequest
import com.sportssoftw.squadcall.model.UpdateOpponentRequest
import com.sportssoftw.squadcall.model.UpdatePlayerRequest
import com.sportssoftw.squadcall.model.UpdateTeamRequest
import com.sportssoftw.squadcall.security.userId
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.koin.ktor.ext.inject

/**
 * Age groups, teams, players and opponents: the shared use cases on the coach's policy, at the clubs
 * server's paths, with its requests and responses, so the apps call both the same way. Only the
 * season differs: creating age groups without one uses the current season (CoachSeasons). The games
 * and stats are the shared gameRoutes (:server:web).
 */
fun Route.structureRoutes() {
    authenticate("auth-jwt") {
        ageGroupRoutes()
        teamRoutes()
        playerRoutes()
        opponentRoutes()
    }
}

private fun RoutingCall.clubIdParam(): String? = request.queryParameters["clubId"]

private suspend fun RoutingCall.clubIdRequired() =
    respond(HttpStatusCode.BadRequest, ErrorResponse("clubId is required", "VAL_001"))

private fun Route.ageGroupRoutes() {
    val getAgeGroups by inject<GetAgeGroupsUseCase>()
    val createAgeGroups by inject<CreateAgeGroupsUseCase>()
    val updateAgeGroup by inject<UpdateAgeGroupUseCase>()
    val deleteAgeGroup by inject<DeleteAgeGroupUseCase>()
    val getAgeGroupDetails by inject<GetAgeGroupDetailsUseCase>()
    val getAgeGroupOpenItems by inject<GetAgeGroupOpenItemsUseCase>()
    val getAgeGroupOverview by inject<GetAgeGroupOverviewUseCase>()
    val getEligiblePlayers by inject<GetEligiblePlayersForAgeGroupUseCase>()
    val addPlayers by inject<AddPlayersToAgeGroupUseCase>()
    val removePlayer by inject<RemovePlayerFromAgeGroupUseCase>()
    val coachSeasons by inject<CoachSeasons>()
    val coachPlans by inject<CoachPlans>()
    val accessPolicy by inject<AccessPolicy>()
    val transactionManager by inject<TransactionManager>()
    val leaveAgeGroup by inject<LeaveAgeGroupUseCase>()
    val spaceMembership by inject<SpaceMembershipRepository>()

    // The age group's details with the plan's answers for the Members tab and Invite staff (no room for more staff, may leave).
    suspend fun detailsOf(userId: String, ageGroupId: String): AgeGroupDetails {
        val details = getAgeGroupDetails(userId, ageGroupId)
        return transactionManager.runInTransaction {
            details.copy(
                staffFullOnPlan = coachPlans.staffFullOn(details.club.id, ageGroupId),
                canLeaveAgeGroup = spaceMembership.canLeaveAgeGroup(userId, ageGroupId)
            )
        }
    }

    route("/age-groups") {
        get {
            val clubId = call.clubIdParam() ?: return@get call.clubIdRequired()
            val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getAgeGroups(userId, clubId))
        }
        post {
            val userId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
            val request = call.receive<CreateAgeGroupsRequest>()
            // Seasons are automatic: the one running today, created the first time it's needed. Only
            // once the caller may create age groups here, so no one else's space gets a season.
            val seasonId = request.seasonId ?: transactionManager.runInTransaction {
                accessPolicy.requireCreateAgeGroups(userId, request.clubId)
                coachSeasons.current(request.clubId).id
            }
            call.respond(HttpStatusCode.Created, createAgeGroups(userId, request.copy(seasonId = seasonId)))
        }
        route("/{ageGroupId}") {
            // The age group and everything in it, its lone players too, for good: the owner's.
            delete {
                val ageGroupId = call.parameters["ageGroupId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
                deleteAgeGroup(userId, ageGroupId)
                call.respond(HttpStatusCode.NoContent)
            }
            patch {
                val ageGroupId = call.parameters["ageGroupId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
                updateAgeGroup(userId, ageGroupId, call.receive<UpdateAgeGroupRequest>())
                call.respond(HttpStatusCode.NoContent)
            }
            get("/details") {
                val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                call.respond(detailsOf(userId, ageGroupId))
            }
            // The age group screen's parts in one read (TECHNICAL_DECISIONS §94); `?training=false` leaves training out.
            get("/overview") {
                val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                val details = detailsOf(userId, ageGroupId)
                call.respond(getAgeGroupOverview(userId, ageGroupId, details, withTraining = call.request.queryParameters["training"] != "false"))
            }
            // The age group Home tab's open items, for what the caller may act on.
            get("/home") {
                val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                call.respond(getAgeGroupOpenItems(userId, ageGroupId))
            }
            // A staff member leaves this age group, after their password (the owner can't).
            post("/leave") {
                val ageGroupId = call.parameters["ageGroupId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                leaveAgeGroup(userId, ageGroupId, call.receive<LeaveAgeGroupRequest>().currentPassword)
                call.respond(HttpStatusCode.NoContent)
            }
            route("/players") {
                // With `limit`, a page (`offset`) searched on `q`; without, all of them.
                get("/eligible") {
                    val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                    val params = call.request.queryParameters
                    val limit = Paging.limitOf(params["limit"])
                    if (limit == null) {
                        call.respond(getEligiblePlayers(userId, ageGroupId))
                    } else {
                        call.respond(getEligiblePlayers.page(userId, ageGroupId, params["q"], limit, Paging.offsetOf(params["offset"])))
                    }
                }
                post {
                    val ageGroupId = call.parameters["ageGroupId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val userId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                    call.respond(HttpStatusCode.Created, addPlayers(userId, ageGroupId, call.receive<AddPlayersToAgeGroupRequest>()))
                }
                delete("/{playerId}") {
                    val ageGroupId = call.parameters["ageGroupId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    val playerId = call.parameters["playerId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    val userId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
                    removePlayer(userId, ageGroupId, playerId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
    }
}

private fun Route.teamRoutes() {
    val getTeams by inject<GetTeamsUseCase>()
    val createTeam by inject<CreateTeamUseCase>()
    val createTeams by inject<CreateTeamsUseCase>()
    val getTeamPlayers by inject<GetTeamPlayersUseCase>()
    val getTeamDetails by inject<GetTeamDetailsUseCase>()
    val updateTeam by inject<UpdateTeamUseCase>()
    val deleteTeam by inject<DeleteTeamUseCase>()

    route("/teams") {
        get {
            val clubId = call.clubIdParam() ?: return@get call.clubIdRequired()
            val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getTeams(userId, clubId))
        }
        post {
            val userId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
            call.respond(HttpStatusCode.Created, createTeam(userId, call.receive<CreateTeamRequest>()))
        }
        post("/batch") {
            val userId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
            call.respond(HttpStatusCode.Created, createTeams(userId, call.receive<CreateTeamsRequest>()))
        }
        route("/{teamId}") {
            get("/players") {
                val teamId = call.parameters["teamId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                call.respond(getTeamPlayers(userId, teamId))
            }
            get("/details") {
                val teamId = call.parameters["teamId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                call.respond(getTeamDetails(userId, teamId))
            }
            patch {
                val teamId = call.parameters["teamId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
                updateTeam(userId, teamId, call.receive<UpdateTeamRequest>())
                call.respond(HttpStatusCode.NoContent)
            }
            // The team and all its matches (DeleteTeamUseCase).
            delete {
                val teamId = call.parameters["teamId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
                deleteTeam(userId, teamId)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

private fun Route.playerRoutes() {
    val getPlayers by inject<GetPlayersUseCase>()
    val getAgeGroupPlayersByClub by inject<GetAgeGroupPlayersByClubUseCase>()
    val createPlayers by inject<CreatePlayersUseCase>()
    val getPlayer by inject<GetPlayerUseCase>()
    val updatePlayer by inject<UpdatePlayerUseCase>()

    route("/players") {
        get("/associations/age-group") {
            val clubId = call.clubIdParam() ?: return@get call.clubIdRequired()
            val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getAgeGroupPlayersByClub(userId, clubId))
        }
        get {
            val clubId = call.clubIdParam() ?: return@get call.clubIdRequired()
            val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            val params = call.request.queryParameters
            // With `limit`: one page, filtered here. Without: the whole list (or a team's pool).
            val limit = Paging.limitOf(params["limit"])
            if (limit != null) {
                call.respond(
                    getPlayers.page(
                        userId, clubId,
                        seasonId = params["seasonId"],
                        ageGroupId = params["ageGroupId"],
                        search = params["q"],
                        limit = limit,
                        offset = Paging.offsetOf(params["offset"])
                    )
                )
            } else {
                call.respond(getPlayers(userId, clubId, params["teamId"]))
            }
        }
        post {
            val userId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
            call.respond(HttpStatusCode.Created, createPlayers(userId, call.receive<CreatePlayersRequest>()))
        }
        route("/{playerId}") {
            get {
                val playerId = call.parameters["playerId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                call.respond(getPlayer(userId, playerId))
            }
            patch {
                val playerId = call.parameters["playerId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
                updatePlayer(userId, playerId, call.receive<UpdatePlayerRequest>())
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

private fun Route.opponentRoutes() {
    val getOpponents by inject<GetOpponentsUseCase>()
    val getOpponentList by inject<GetOpponentListUseCase>()
    val createOpponent by inject<CreateOpponentUseCase>()
    val getOpponentDetails by inject<GetOpponentDetailsUseCase>()
    val updateOpponent by inject<UpdateOpponentUseCase>()
    val deleteOpponent by inject<DeleteOpponentUseCase>()

    route("/opponents") {
        get {
            val clubId = call.clubIdParam() ?: return@get call.clubIdRequired()
            val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getOpponents(userId, clubId, call.request.queryParameters["ageGroupId"]))
        }
        // The Opponents screen. With `limit`, a page (`offset`) searched on `q`; without, the whole list.
        get("/list") {
            val params = call.request.queryParameters
            val clubId = call.clubIdParam() ?: return@get call.clubIdRequired()
            val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(
                getOpponentList(
                    userId, clubId, params["ageGroupId"],
                    search = params["q"],
                    limit = Paging.limitOf(params["limit"]),
                    offset = Paging.offsetOf(params["offset"])
                )
            )
        }
        post {
            val clubId = call.clubIdParam() ?: return@post call.clubIdRequired()
            val userId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
            call.respond(HttpStatusCode.Created, createOpponent(userId, clubId, call.receive<CreateOpponentRequest>()))
        }
        get("/{opponentId}") {
            val opponentId = call.parameters["opponentId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getOpponentDetails(userId, opponentId))
        }
        // The opponent and every game against it, for good: the owner's.
        delete("/{opponentId}") {
            val opponentId = call.parameters["opponentId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
            val userId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
            deleteOpponent(userId, opponentId)
            call.respond(HttpStatusCode.NoContent)
        }
        patch("/{opponentId}") {
            val opponentId = call.parameters["opponentId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
            val userId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
            updateOpponent(userId, opponentId, call.receive<UpdateOpponentRequest>())
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
