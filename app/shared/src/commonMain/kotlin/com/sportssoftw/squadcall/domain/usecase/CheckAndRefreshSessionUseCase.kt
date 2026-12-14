package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.data.cache.expiryMillisOf
import com.sportssoftw.squadcall.data.remote.ApiException
import com.sportssoftw.squadcall.domain.repository.AuthRepository
import com.sportssoftw.squadcall.domain.repository.SessionRepository
import com.sportssoftw.squadcall.model.RefreshTokenRequest

/**
 * Run once at app start (Splash). Returns whether the user should stay signed in.
 *
 * Only a 401 from the refresh endpoint means the session is really over (refresh token unknown,
 * expired, or revoked), so only that clears it. Any other failure -- no network, server unreachable
 * (e.g. on mobile data against a LAN dev server), a 5xx -- keeps the stored session and lets the user
 * in; the next screen shows its own retryable error, and the authenticated client refreshes on the
 * next 401 once the server is reachable again.
 *
 * An access token with more than an hour left is still good, so the refresh call is skipped (the server's
 * cost, TECHNICAL_DECISIONS §94): the authenticated client renews it on the first 401 anyway. A token that
 * isn't readable, or is close to its end, is refreshed as before.
 */
class CheckAndRefreshSessionUseCase(
    private val authRepository: AuthRepository,
    private val sessionRepository: SessionRepository,
    // The clock; a test moves it.
    private val now: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() }
) {
    suspend operator fun invoke(): Boolean {
        val refreshToken = sessionRepository.getRefreshToken() ?: return false

        val expiresAt = sessionRepository.getToken()?.let(::expiryMillisOf)
        if (expiresAt != null && expiresAt - now() > SKIP_REFRESH_MILLIS) return true

        return try {
            val response = authRepository.refreshToken(RefreshTokenRequest(refreshToken))
            sessionRepository.saveToken(response.accessToken)
            sessionRepository.saveRefreshToken(response.refreshToken)
            true
        } catch (e: ApiException) {
            if (e.statusCode == 401) {
                sessionRepository.clearSession()
                false
            } else {
                true
            }
        } catch (e: Exception) {
            true
        }
    }

    private companion object {
        const val SKIP_REFRESH_MILLIS = 60 * 60 * 1000L
    }
}
