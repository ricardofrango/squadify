package com.sportssoftw.squadcall.presentation.routes

import com.sportssoftw.squadcall.domain.usecase.ImageFormat
import com.sportssoftw.squadcall.domain.usecase.ImagePaths
import com.sportssoftw.squadcall.domain.usecase.GetPublicClubLogoUseCase
import com.sportssoftw.squadcall.domain.usecase.GetPublicAgeGroupLogoUseCase
import com.sportssoftw.squadcall.domain.usecase.GetPublicOpponentLogoUseCase
import com.sportssoftw.squadcall.domain.usecase.GetPublicPlayerPhotoUseCase
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import org.koin.ktor.ext.inject

// The only images served without signing in, for push notifications (Android downloads a
// notification's image itself): a club's, an age group's (its crest) and an opponent's current logo, and -- behind a signed,
// expiring link -- a goal scorer's photo. See GetPublicClubLogoUseCase and PublicImageLinks.
fun Route.publicImageRoutes() {
    val getPublicClubLogoUseCase by inject<GetPublicClubLogoUseCase>()
    val getPublicOpponentLogoUseCase by inject<GetPublicOpponentLogoUseCase>()
    val getPublicAgeGroupLogoUseCase by inject<GetPublicAgeGroupLogoUseCase>()
    val getPublicPlayerPhotoUseCase by inject<GetPublicPlayerPhotoUseCase>()

    get("/public/clubs/{clubId}/logo/{file}") {
        val clubId = call.parameters["clubId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        val (imageId, extension) = ImagePaths.parseFile(call.parameters["file"].orEmpty()) ?: return@get call.respond(HttpStatusCode.NotFound)
        val bytes = getPublicClubLogoUseCase(clubId, imageId, extension)
        // A new image id on every upload, so the file never changes under a path: cache it for good.
        call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
        call.respondBytes(bytes, ContentType.parse(ImageFormat.contentType(extension) ?: "image/png"))
    }

    get("/public/opponents/{opponentId}/logo/{file}") {
        val opponentId = call.parameters["opponentId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        val (imageId, extension) = ImagePaths.parseFile(call.parameters["file"].orEmpty()) ?: return@get call.respond(HttpStatusCode.NotFound)
        val bytes = getPublicOpponentLogoUseCase(opponentId, imageId, extension)
        call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
        call.respondBytes(bytes, ContentType.parse(ImageFormat.contentType(extension) ?: "image/png"))
    }

    get("/public/age-groups/{ageGroupId}/logo/{file}") {
        val ageGroupId = call.parameters["ageGroupId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        val (imageId, extension) = ImagePaths.parseFile(call.parameters["file"].orEmpty()) ?: return@get call.respond(HttpStatusCode.NotFound)
        val bytes = getPublicAgeGroupLogoUseCase(ageGroupId, imageId, extension)
        call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
        call.respondBytes(bytes, ContentType.parse(ImageFormat.contentType(extension) ?: "image/png"))
    }

    get("/public/players/{playerId}/photo/{file}") {
        val playerId = call.parameters["playerId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        val (imageId, extension) = ImagePaths.parseFile(call.parameters["file"].orEmpty()) ?: return@get call.respond(HttpStatusCode.NotFound)
        val bytes = getPublicPlayerPhotoUseCase(
            playerId, imageId,
            expires = call.request.queryParameters["exp"]?.toLongOrNull(),
            sig = call.request.queryParameters["sig"],
            extension = extension
        )
        // A minor's photo behind an expiring link: no shared caches.
        call.response.header(HttpHeaders.CacheControl, "private, max-age=86400")
        call.respondBytes(bytes, ContentType.parse(ImageFormat.contentType(extension) ?: "image/png"))
    }
}
