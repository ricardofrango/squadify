package com.sportssoftw.squadcall.presentation.routes

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.repository.UserRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.domain.usecase.CreateExportGrantUseCase
import com.sportssoftw.squadcall.domain.usecase.ExportAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.ImportAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.ListExportableAgeGroupsUseCase
import com.sportssoftw.squadcall.domain.usecase.ListImportableAgeGroupsUseCase
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.AgeGroupBundle
import com.sportssoftw.squadcall.model.ExportableAgeGroup
import com.sportssoftw.squadcall.model.ListSourceAgeGroupsRequest
import com.sportssoftw.squadcall.model.ImportAgeGroupRequest
import com.sportssoftw.squadcall.model.UserStatus
import com.sportssoftw.squadcall.security.userId
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.koin.ktor.ext.inject

/**
 * Which other servers an age group may be imported from (TECHNICAL_DECISIONS §81): [allowed] by their address; those
 * in [crossEnvironment] (another environment, e.g. staging into production) only for a platform admin.
 */
data class ImportSources(val allowed: Set<String>, val crossEnvironment: Set<String>, val platformAdminEmails: Set<String>)

/**
 * The age group import on this server (TECHNICAL_DECISIONS §81). Export, read by the other server with a grant
 * (no sign-in: the grant is the permission): the grant itself, the list of age groups it may read, and one bundle,
 * which uses the grant up. Import, by a signed-in user into a club they may edit: the source's bundle is fetched with
 * the grant and written in one transaction.
 */
fun Route.ageGroupImportRoutes(sources: ImportSources, importEnabled: Boolean) {
    val createGrant by inject<CreateExportGrantUseCase>()
    val listExportable by inject<ListExportableAgeGroupsUseCase>()
    val exportBundle by inject<ExportAgeGroupUseCase>()
    val importAgeGroup by inject<ImportAgeGroupUseCase>()
    val users by inject<UserRepository>()
    val transactionManager by inject<TransactionManager>()
    val accessPolicy by inject<AccessPolicy>()
    val listImportable by inject<ListImportableAgeGroupsUseCase>()
    // The other server's replies are JSON: the client reads them into the bundle and the list.
    val client = HttpClient(CIO) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } }

    authenticate("auth-jwt") {
        route("/export/grants") {
            post {
                val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
                call.respond(createGrant(currentUserId))
            }
        }
        // The age groups a grant offers into a club, for the importing app's list: which of them are imported already.
        post("/import/source/age-groups") {
            val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
            if (!importEnabled) throw ForbiddenException(IMPORT_OFF)
            val request = call.receive<ListSourceAgeGroupsRequest>()
            val source = request.sourceUrl.trim().trimEnd('/')
            if (source !in sources.allowed) throw ValidationException("This server doesn't import from $source: set IMPORT_SOURCES on this server to that address")
            if (source in sources.crossEnvironment) requirePlatformAdmin(currentUserId, users, transactionManager, sources.platformAdminEmails)
            accessPolicy.requireEditClub(currentUserId, request.clubId, "Only club admins or coordinators can import an age group")
            val response = client.get("$source/v1/export/age-groups") { header(EXPORT_GRANT_HEADER, request.grant) }
            if (!response.status.isSuccess()) throw ValidationException("The other server refused the list (${response.status.value})")
            val offered: List<ExportableAgeGroup> = response.body()
            call.respond(listImportable(currentUserId, request.clubId, source, offered))
        }
        post("/import/age-groups") {
            val currentUserId = call.userId ?: return@post call.respond(HttpStatusCode.Unauthorized)
            if (!importEnabled) throw ForbiddenException(IMPORT_OFF)
            val request = call.receive<ImportAgeGroupRequest>()
            val source = request.sourceUrl.trim().trimEnd('/')
            if (source !in sources.allowed) throw ValidationException("This server doesn't import from $source: set IMPORT_SOURCES on this server to that address")
            if (source in sources.crossEnvironment) requirePlatformAdmin(currentUserId, users, transactionManager, sources.platformAdminEmails)
            val response = client.get("$source/v1/export/age-groups/${request.sourceAgeGroupId}/bundle") {
                header(EXPORT_GRANT_HEADER, request.grant)
            }
            if (!response.status.isSuccess()) throw ValidationException("The other server refused the import (${response.status.value})")
            val bundle: AgeGroupBundle = response.body()
            call.respond(HttpStatusCode.Created, importAgeGroup(currentUserId, request.clubId, source, bundle))
        }
    }

    // Read by the other server with the grant, not by a signed-in user.
    get("/export/age-groups") {
        val grant = call.request.headers[EXPORT_GRANT_HEADER] ?: return@get call.respond(HttpStatusCode.Unauthorized)
        call.respond(listExportable(grant))
    }
    get("/export/age-groups/{ageGroupId}/bundle") {
        val grant = call.request.headers[EXPORT_GRANT_HEADER] ?: return@get call.respond(HttpStatusCode.Unauthorized)
        val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        call.respond(exportBundle(grant, ageGroupId))
    }
}

private const val EXPORT_GRANT_HEADER = "X-Export-Grant"

// The age group import is off on this server (its feature flag, §82): the import is refused, and the apps hide it.
private const val IMPORT_OFF = "The age group import is not available on this server"

private suspend fun requirePlatformAdmin(
    userId: String,
    users: UserRepository,
    transactionManager: TransactionManager,
    adminEmails: Set<String>,
) {
    // The user table is read in a transaction (Exposed needs one to run the query).
    val user = transactionManager.runInTransaction { users.findById(userId) }
    val admin = user != null && user.status == UserStatus.ACTIVE && (user.isPlatformAdmin || user.email.lowercase() in adminEmails)
    if (!admin) throw ForbiddenException("Only a platform admin can import from another environment")
}
