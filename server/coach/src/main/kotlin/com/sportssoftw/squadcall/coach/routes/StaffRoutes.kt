package com.sportssoftw.squadcall.coach.routes

import com.sportssoftw.squadcall.presentation.routes.appLanguage
import com.sportssoftw.squadcall.coach.domain.AcceptStaffInviteUseCase
import com.sportssoftw.squadcall.coach.domain.CreateStaffInviteUseCase
import com.sportssoftw.squadcall.coach.domain.GetStaffInvitesSummaryUseCase
import com.sportssoftw.squadcall.coach.domain.GetStaffInvitesUseCase
import com.sportssoftw.squadcall.coach.domain.RemoveStaffUseCase
import com.sportssoftw.squadcall.coach.domain.RevokeStaffInviteUseCase
import com.sportssoftw.squadcall.model.CreateStaffInviteRequest
import com.sportssoftw.squadcall.security.userId
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receiveNullable
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.koin.ktor.ext.inject

/**
 * Staff: the owner shares a code for an age group, whoever uses it joins as staff, and the owner can
 * withdraw a code or take someone off. The age group's staff list itself is in its details.
 */
fun Route.staffRoutes() {
    val createInvite by inject<CreateStaffInviteUseCase>()
    val getInvites by inject<GetStaffInvitesUseCase>()
    val getInvitesSummary by inject<GetStaffInvitesSummaryUseCase>()
    val revokeInvite by inject<RevokeStaffInviteUseCase>()
    val acceptInvite by inject<AcceptStaffInviteUseCase>()
    val removeStaff by inject<RemoveStaffUseCase>()

    authenticate("auth-jwt") {
        route("/age-groups/{ageGroupId}") {
            route("/invites") {
                get {
                    val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                    call.respond(getInvites(userId, ageGroupId))
                }
                // The codes and whether the plan has room for more staff, in one read (the Invite staff screen).
                get("/summary") {
                    val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val userId = call.userId ?: return@get call.respond(HttpStatusCode.Unauthorized)
                    call.respond(getInvitesSummary(userId, ageGroupId))
                }
                post {
                    val ageGroupId = call.parameters["ageGroupId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val userId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                    // No body: a code to share by hand. With an email: also sent there.
                    val request = runCatching { call.receiveNullable<CreateStaffInviteRequest>() }.getOrNull() ?: CreateStaffInviteRequest()
                    // The email's language: the one the app sends in the body, or its Accept-Language.
                    call.respond(HttpStatusCode.Created, createInvite(userId, ageGroupId, request.copy(language = request.language ?: call.appLanguage())))
                }
                delete("/{code}") {
                    val ageGroupId = call.parameters["ageGroupId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    val code = call.parameters["code"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    val userId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
                    revokeInvite(userId, ageGroupId, code)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
            delete("/staff/{userId}") {
                val ageGroupId = call.parameters["ageGroupId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                val staffUserId = call.parameters["userId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                val userId = call.userId ?: return@delete call.respond(HttpStatusCode.Unauthorized)
                removeStaff(userId, ageGroupId, staffUserId)
                call.respond(HttpStatusCode.NoContent)
            }
        }

        // Using a code: joins the space as staff on its age group, and returns the space.
        post("/invites/{code}/accept") {
            val code = call.parameters["code"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val userId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
            call.respond(acceptInvite(userId, code))
        }
    }
}
