package com.sportssoftw.squadcall.presentation.routes

import com.sportssoftw.squadcall.domain.usecase.*
import com.sportssoftw.squadcall.exception.PlanLimitException
import com.sportssoftw.squadcall.model.*
import com.sportssoftw.squadcall.security.JwtTokens
import com.sportssoftw.squadcall.security.userId
import io.ktor.http.*
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import org.koin.ktor.ext.inject

/**
 * The game routes both servers serve, at the same paths with the same requests and responses
 * (TECHNICAL_DECISIONS §72): matches, call-ups, the live game and its WebSockets, the record and
 * report, the season records, full stats and a player's season stats. Each server mounts them with
 * its own [tokens], which the WebSockets check (browser WebSockets can't send an Authorization
 * header, so the token comes as a query parameter); everything else is behind `auth-jwt`.
 */
fun Route.gameRoutes(tokens: JwtTokens) {
    val createMatchUseCase by inject<CreateMatchUseCase>()
    val getMatchesUseCase by inject<GetMatchesUseCase>()
    val getMatchDetailsUseCase by inject<GetMatchDetailsUseCase>()
    val updateMatchUseCase by inject<UpdateMatchUseCase>()
    val deleteMatchUseCase by inject<DeleteMatchUseCase>()
    val updateMatchStatusUseCase by inject<UpdateMatchStatusUseCase>()
    val manageCallUpsUseCase by inject<ManageCallUpsUseCase>()
    val addMatchEventUseCase by inject<AddMatchEventUseCase>()
    val deleteMatchEventUseCase by inject<DeleteMatchEventUseCase>()
    val saveMatchRecordUseCase by inject<SaveMatchRecordUseCase>()
    val moveSubstitutionUseCase by inject<MoveSubstitutionUseCase>()
    val editMatchEventUseCase by inject<EditMatchEventUseCase>()
    val getMatchEventsUseCase by inject<GetMatchEventsUseCase>()
    val getMatchScoreUseCase by inject<GetMatchScoreUseCase>()
    val getLiveMatchUpdatesUseCase by inject<GetLiveMatchUpdatesUseCase>()
    val startMatchUseCase by inject<StartMatchUseCase>()
    val setMatchLineupUseCase by inject<SetMatchLineupUseCase>()
    val pauseMatchUseCase by inject<PauseMatchUseCase>()
    val takeOverLiveMatchUseCase by inject<TakeOverLiveMatchUseCase>()
    val resumeMatchUseCase by inject<ResumeMatchUseCase>()
    val setMatchMinuteUseCase by inject<SetMatchMinuteUseCase>()
    val getMatchReportUseCase by inject<GetMatchReportUseCase>()
    val saveMatchReportUseCase by inject<SaveMatchReportUseCase>()
    val getClubMatchesUpdatesUseCase by inject<GetClubMatchesUpdatesUseCase>()
    val getTeamSeasonRecordUseCase by inject<GetTeamSeasonRecordUseCase>()
    val getTeamOverviewUseCase by inject<GetTeamOverviewUseCase>()
    val getAgeGroupSeasonRecordUseCase by inject<GetAgeGroupSeasonRecordUseCase>()
    val getFullStatsUseCase by inject<GetFullStatsUseCase>()
    val getPlayerSeasonStatsUseCase by inject<GetPlayerSeasonStatsUseCase>()
    val linkOpponentPlayer by inject<LinkOpponentPlayerUseCase>()
    val unlinkOpponentPlayer by inject<UnlinkOpponentPlayerUseCase>()
    val getOpponentPlayerSuggestions by inject<GetOpponentPlayerSuggestionsUseCase>()
    val getOpponentPlayers by inject<GetOpponentPlayersUseCase>()
    val getOpponentPlayerFilterOptions by inject<GetOpponentPlayerFilterOptionsUseCase>()
    val getOpponentPlayerDetails by inject<GetOpponentPlayerDetailsUseCase>()
    val updateOpponentPlayer by inject<UpdateOpponentPlayerUseCase>()
    val deleteOpponentPlayer by inject<DeleteOpponentPlayerUseCase>()

    authenticate("auth-jwt") {
        // The opponent's scouting list (docs/superpowers/specs/2026-12-17-opponent-players-design.md): the
        // saved players of one opponent for the add sheet, the club's Players tab, and one player.
        route("/opponents/{opponentId}/players") {
            get {
                val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                val opponentId = call.parameters["opponentId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val params = call.request.queryParameters
                call.respond(getOpponentPlayerSuggestions(currentUserId, opponentId, params["matchId"], params["q"]))
            }
        }
        route("/opponent-players") {
            // The referenced players list's filter choices: the opponents, positions and birth years it has.
            route("/filters") {
                get {
                    val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                    val clubId = call.request.queryParameters["clubId"] ?: return@get call.respond(
                        HttpStatusCode.BadRequest,
                        ErrorResponse("clubId is required", "VAL_001")
                    )
                    call.respond(getOpponentPlayerFilterOptions(currentUserId, clubId))
                }
            }
            get {
                val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                val params = call.request.queryParameters
                val clubId = params["clubId"] ?: return@get call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorResponse("clubId is required", "VAL_001")
                )
                val position = params["position"]?.let { raw ->
                    OpponentPlayerPosition.entries.firstOrNull { it.name == raw }
                        ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("position must be GOALKEEPER, DEFENDER, MIDFIELD, WINGER or STRIKER", "VAL_001"))
                }
                val birthYear = params["birthYear"]?.let { raw ->
                    raw.toIntOrNull() ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("birthYear must be a year", "VAL_001"))
                }
                // "Rating above N": N is a whole number from 0 to 9, as the filter offers it.
                val ratingAbove = params["ratingAbove"]?.let { raw ->
                    raw.toIntOrNull()?.takeIf { it in 0..9 }
                        ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("ratingAbove must be a whole number from 0 to 9", "VAL_001"))
                }
                call.respond(
                    getOpponentPlayers(
                        currentUserId, clubId, params["opponentId"], position, birthYear, ratingAbove, params["q"],
                        limit = Paging.limitOf(params["limit"]) ?: Paging.PAGE_SIZE,
                        offset = Paging.offsetOf(params["offset"])
                    )
                )
            }
            route("/{playerId}") {
                get {
                    val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                    val playerId = call.parameters["playerId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    call.respond(getOpponentPlayerDetails(currentUserId, playerId))
                }
                patch {
                    val currentUserId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
                    val playerId = call.parameters["playerId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                    call.respond(updateOpponentPlayer(currentUserId, playerId, call.receive<OpponentPlayerInput>()))
                }
                delete {
                    val currentUserId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
                    val playerId = call.parameters["playerId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    deleteOpponentPlayer(currentUserId, playerId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }

        route("/matches") {
            get {
                val clubId = call.request.queryParameters["clubId"] ?: return@get call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorResponse("clubId is required", "VAL_001")
                )
                val teamId = call.request.queryParameters["teamId"]
                val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                val params = call.request.queryParameters
                // With `limit`: one page of the club Matches tab, filtered here. Without it: the whole
                // list, for app builds from before paging.
                val limit = Paging.limitOf(params["limit"])
                if (limit != null) {
                    val status = params["status"]?.let { s -> MatchListStatus.entries.firstOrNull { it.name == s } }
                        ?: return@get call.respond(HttpStatusCode.BadRequest, ErrorResponse("status must be NOT_PLAYED, UPCOMING or FINISHED", "VAL_001"))
                    return@get call.respond(
                        getMatchesUseCase.page(
                            currentUserId, clubId, status,
                            seasonId = params["seasonId"],
                            ageGroupId = params["ageGroupId"],
                            teamId = teamId,
                            limit = limit,
                            offset = Paging.offsetOf(params["offset"])
                        )
                    )
                }
                val matches = getMatchesUseCase(currentUserId, clubId, teamId)
                call.respond(matches)
            }

            post {
                val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                val request = call.receive<CreateMatchRequest>()
                val match = createMatchUseCase(currentUserId, request)
                call.respond(HttpStatusCode.Created, match)
            }

            route("/{matchId}") {
                get {
                    val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val details = getMatchDetailsUseCase(currentUserId, matchId)
                    call.respond(details)
                }

                patch {
                    val currentUserId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                    val request = call.receive<UpdateMatchRequest>()

                    val success = updateMatchUseCase(currentUserId, matchId, request)
                    if (success) {
                        call.respond(HttpStatusCode.NoContent)
                    } else {
                        call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to update match"))
                    }
                }

                delete {
                    val currentUserId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)

                    val success = deleteMatchUseCase(currentUserId, matchId)
                    if (success) {
                        call.respond(HttpStatusCode.NoContent)
                    } else {
                        call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to delete match"))
                    }
                }

                // The coach's post-match report and per-player ratings -- FINISHED matches only.
                route("/report") {
                    get {
                        val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                        call.respond(getMatchReportUseCase(currentUserId, matchId))
                    }
                    put {
                        val currentUserId = call.userId ?: return@put call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@put call.respond(HttpStatusCode.BadRequest)
                        val request = call.receive<SaveMatchReportRequest>()
                        call.respond(saveMatchReportUseCase(currentUserId, matchId, request))
                    }
                }

                // The game's opponent players (the report's "Jogadores a observar"). Linking a new player
                // creates it under the opponent first; unlinking leaves the player on the opponent's list.
                route("/opponent-players") {
                    post {
                        val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                        val request = call.receive<LinkOpponentPlayerRequest>()
                        call.respond(HttpStatusCode.Created, linkOpponentPlayer(currentUserId, matchId, request))
                    }
                    delete("/{playerId}") {
                        val currentUserId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                        val playerId = call.parameters["playerId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                        unlinkOpponentPlayer(currentUserId, matchId, playerId)
                        call.respond(HttpStatusCode.NoContent)
                    }
                }

                patch("/status") {
                    val currentUserId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                    val request = call.receive<UpdateMatchStatusRequest>()

                    val success = updateMatchStatusUseCase(currentUserId, matchId, request.status)
                    if (success) {
                        call.respond(HttpStatusCode.NoContent)
                    } else {
                        call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to update match status"))
                    }
                }

                post("/start") {
                    val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val request = call.receive<StartMatchRequest>()

                    val success = startMatchUseCase(currentUserId, matchId, request)
                    if (success) {
                        call.respond(HttpStatusCode.NoContent)
                    } else {
                        call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to start match"))
                    }
                }

                // The live pitch view: the formation and who stands in each position (see Formation.kt).
                put("/lineup") {
                    val currentUserId = call.userId ?: return@put call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@put call.respond(HttpStatusCode.BadRequest)
                    val request = call.receive<SetMatchLineupRequest>()
                    call.respond(setMatchLineupUseCase(currentUserId, matchId, request))
                }

                // Another person with the permission takes the game over (TakeOverLiveMatchUseCase).
                post("/take-over") {
                    val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@post call.respond(HttpStatusCode.BadRequest)

                    takeOverLiveMatchUseCase(currentUserId, matchId)
                    call.respond(HttpStatusCode.NoContent)
                }

                post("/pause") {
                    val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@post call.respond(HttpStatusCode.BadRequest)

                    val success = pauseMatchUseCase(currentUserId, matchId)
                    if (success) {
                        call.respond(HttpStatusCode.NoContent)
                    } else {
                        call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to pause match"))
                    }
                }

                post("/resume") {
                    val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@post call.respond(HttpStatusCode.BadRequest)

                    val success = resumeMatchUseCase(currentUserId, matchId)
                    if (success) {
                        call.respond(HttpStatusCode.NoContent)
                    } else {
                        call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to resume match"))
                    }
                }

                patch("/minute") {
                    val currentUserId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                    val request = call.receive<SetMatchMinuteRequest>()

                    val success = setMatchMinuteUseCase(currentUserId, matchId, request.minute)
                    if (success) {
                        call.respond(HttpStatusCode.NoContent)
                    } else {
                        call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to set match minute"))
                    }
                }

                // After the game: correct its goals and cards, or enter a game not followed live.
                put("/record") {
                    val currentUserId = call.userId ?: return@put call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@put call.respond(HttpStatusCode.BadRequest)
                    val request = call.receive<SaveMatchRecordRequest>()
                    call.respond(saveMatchRecordUseCase(currentUserId, matchId, request))
                }

                // During the game or after it: move a substitution (both its records) to another minute and half.
                patch("/substitutions") {
                    val currentUserId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
                    val matchId = call.parameters["matchId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                    val request = call.receive<MoveSubstitutionRequest>()
                    call.respond(moveSubstitutionUseCase(currentUserId, matchId, request))
                }

                route("/events") {
                    get {
                        val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                        val events = getMatchEventsUseCase(currentUserId, matchId)
                        call.respond(events)
                    }

                    get("/score") {
                        val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                        val score = getMatchScoreUseCase(currentUserId, matchId)
                        call.respond(score)
                    }

                    post {
                        val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                        val request = call.receive<CreateMatchEventRequest>()

                        val event = addMatchEventUseCase(currentUserId, matchId, request)
                        if (call.wantsState()) {
                            // The events and score after it, so the app doesn't read them again.
                            call.respond(
                                HttpStatusCode.Created,
                                MatchEventAdded(event, getMatchEventsUseCase(currentUserId, matchId), getMatchScoreUseCase(currentUserId, matchId))
                            )
                        } else {
                            call.respond(HttpStatusCode.Created, event)
                        }
                    }

                    // During the game or after it: edit a goal or card in place (minute, half, scorer, assist, goalkeeper, colour).
                    patch("/{eventId}") {
                        val currentUserId = call.userId ?: return@patch call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                        val eventId = call.parameters["eventId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
                        val request = call.receive<EditMatchEventRequest>()
                        call.respond(editMatchEventUseCase(currentUserId, matchId, eventId, request))
                    }

                    delete("/{eventId}") {
                        val currentUserId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                        val eventId = call.parameters["eventId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)

                        val success = deleteMatchEventUseCase(currentUserId, matchId, eventId)
                        if (success && call.wantsState()) {
                            call.respond(MatchEventsState(getMatchEventsUseCase(currentUserId, matchId), getMatchScoreUseCase(currentUserId, matchId)))
                        } else if (success) {
                            call.respond(HttpStatusCode.NoContent)
                        } else {
                            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to delete match event"))
                        }
                    }
                }

                route("/call-up") {
                    post {
                        val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                        val matchId = call.parameters["matchId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                        val request = call.receive<ManageCallUpRequest>()

                        val success = manageCallUpsUseCase(currentUserId, matchId, request)
                        if (success) {
                            call.respond(HttpStatusCode.OK)
                        } else {
                            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("Failed to manage call-ups"))
                        }
                    }
                }
            }
        }

        // Finished matches + players' stats lines for the season record and leaders (design 31).
        get("/teams/{teamId}/season-record") {
            val teamId = call.parameters["teamId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getTeamSeasonRecordUseCase(currentUserId, teamId))
        }

        // The team screen's parts in one read: its details, season record and Full stats (TECHNICAL_DECISIONS §94).
        get("/teams/{teamId}/overview") {
            val teamId = call.parameters["teamId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getTeamOverviewUseCase(currentUserId, teamId))
        }

        // Every player's stats for the Full stats table: only those who played for this team.
        get("/teams/{teamId}/full-stats") {
            val teamId = call.parameters["teamId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getFullStatsUseCase.team(currentUserId, teamId))
        }

        // Every team's season record + the pool, for the Stats and Members tabs (design 33).
        get("/age-groups/{ageGroupId}/season-record") {
            val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getAgeGroupSeasonRecordUseCase(currentUserId, ageGroupId))
        }

        // Every pool player's stats for the Full stats table.
        get("/age-groups/{ageGroupId}/full-stats") {
            val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getFullStatsUseCase.ageGroup(currentUserId, ageGroupId))
        }

        // Every season's per-match stats lines (design 30); totals are derived client-side.
        get("/players/{playerId}/season-stats") {
            val playerId = call.parameters["playerId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            val currentUserId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
            call.respond(getPlayerSeasonStatsUseCase(currentUserId, playerId))
        }
    }

    // 2. WebSocket Route with specific Token handling (outside of main authenticate block)
    route("/matches/{matchId}/live") {
        webSocket {
            val matchId = call.parameters["matchId"] ?: return@webSocket

            // Browser WebSockets do not support custom headers like Authorization.
            // We use a query parameter 'token' for authentication.
            try {
                val currentUserId = call.request.queryParameters["token"]
                    ?.run { tokens.verifier.verify(this).subject }
                    ?: run {
                        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                        return@webSocket
                    }

                getLiveMatchUpdatesUseCase(currentUserId, matchId)
                    .collect(::sendSerialized)
            } catch (e: PlanLimitException) {
                // Not on the space's plan: the reason says so, and the app stops trying.
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, PLAN_LIMIT_CODE))
            } catch (e: Exception) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Forbidden or Not Found"))
            }
        }
    }

    // The club-wide Matches tab's live updates (§28), with the same token-query-param auth.
    route("/clubs/{clubId}/matches/live") {
        webSocket {
            val clubId = call.parameters["clubId"] ?: return@webSocket

            try {
                val currentUserId = call.request.queryParameters["token"]
                    ?.run { tokens.verifier.verify(this).subject }
                    ?: run {
                        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                        return@webSocket
                    }

                getClubMatchesUpdatesUseCase(currentUserId, clubId)
                    .collect(::sendSerialized)
            } catch (e: PlanLimitException) {
                // Not on the space's plan: the reason says so, and the app stops trying.
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, PLAN_LIMIT_CODE))
            } catch (e: Exception) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Forbidden or Not Found"))
            }
        }
    }
}

/** Whether the app asked for the match's events and score in the answer to a change (`?include=state`). */
private fun ApplicationCall.wantsState(): Boolean = request.queryParameters["include"] == "state"
