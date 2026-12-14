package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.model.PasswordResetConfirmRequest
import com.sportssoftw.squadcall.model.PasswordResetRequest
import com.sportssoftw.squadcall.data.remote.ApiException
import com.sportssoftw.squadcall.domain.repository.AuthRepository
import com.sportssoftw.squadcall.domain.repository.SessionRepository
import com.sportssoftw.squadcall.model.LoginRequest
import com.sportssoftw.squadcall.model.LoginResponse
import com.sportssoftw.squadcall.model.RefreshTokenRequest
import com.sportssoftw.squadcall.model.RegisterRequest
import com.sportssoftw.squadcall.model.TokenResponse
import com.sportssoftw.squadcall.model.User
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The app-start session check: only a 401 from the refresh endpoint ends the session. Being offline or
 * unable to reach the server must not log the user out.
 */
class CheckAndRefreshSessionUseCaseTest {

    private class FakeSessionRepository(
        var access: String? = "old-access",
        var refresh: String? = "old-refresh"
    ) : SessionRepository {
        override fun saveToken(token: String) { access = token }
        override fun getToken(): String? = access
        override fun saveRefreshToken(token: String) { refresh = token }
        override fun getRefreshToken(): String? = refresh
        override fun clearSession() { access = null; refresh = null }
    }

    private class FakeAuthRepository(private val onRefresh: () -> TokenResponse) : AuthRepository {
        override suspend fun login(request: LoginRequest): LoginResponse = error("unused")
        override suspend fun register(request: RegisterRequest): User = error("unused")
        override suspend fun refreshToken(request: RefreshTokenRequest): TokenResponse = onRefresh()
        override suspend fun requestPasswordReset(request: PasswordResetRequest) = Unit
        override suspend fun confirmPasswordReset(request: PasswordResetConfirmRequest) = Unit
    }

    @Test
    fun aSuccessfulRefreshStoresTheNewTokensAndStaysSignedIn() = runTest {
        val session = FakeSessionRepository()
        val useCase = CheckAndRefreshSessionUseCase(FakeAuthRepository { TokenResponse("new-access", "new-refresh") }, session)

        assertTrue(useCase())
        assertEquals("new-access", session.access)
        assertEquals("new-refresh", session.refresh)
    }

    @Test
    fun a401FromTheRefreshEndpointClearsTheSession() = runTest {
        val session = FakeSessionRepository()
        val useCase = CheckAndRefreshSessionUseCase(
            FakeAuthRepository { throw ApiException(401, "AUTH_001", "Invalid refresh token") }, session
        )

        assertFalse(useCase())
        assertNull(session.access)
        assertNull(session.refresh)
    }

    @Test
    fun aNetworkFailureKeepsTheSessionAndStaysSignedIn() = runTest {
        val session = FakeSessionRepository()
        val useCase = CheckAndRefreshSessionUseCase(
            FakeAuthRepository { throw RuntimeException("Unable to resolve host") }, session
        )

        assertTrue(useCase())
        assertEquals("old-access", session.access)
        assertEquals("old-refresh", session.refresh)
    }

    @Test
    fun aServerErrorKeepsTheSessionAndStaysSignedIn() = runTest {
        val session = FakeSessionRepository()
        val useCase = CheckAndRefreshSessionUseCase(
            FakeAuthRepository { throw ApiException(503, null, "Service unavailable") }, session
        )

        assertTrue(useCase())
        assertEquals("old-refresh", session.refresh)
    }

    @Test
    fun noStoredRefreshTokenMeansSignedOutWithoutCallingTheServer() = runTest {
        val session = FakeSessionRepository(access = null, refresh = null)
        val useCase = CheckAndRefreshSessionUseCase(FakeAuthRepository { error("must not be called") }, session)

        assertFalse(useCase())
    }

    // ---- An access token with more than an hour left is not refreshed again (TECHNICAL_DECISIONS §94) ----

    private val nowMillis = 1_800_000_000_000L

    /** An access token (a JWT, unsigned here: only its claims are read) that ends [secondsLeft] after [nowMillis]. */
    private fun accessTokenEndingIn(secondsLeft: Long): String {
        val encode = { json: String -> Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(json.encodeToByteArray()) }
        val exp = nowMillis / 1000 + secondsLeft
        return "${encode("{\"alg\":\"HS256\"}")}.${encode("{\"sub\":\"u1\",\"exp\":$exp}")}.signature"
    }

    @Test
    fun aTokenWithMoreThanAnHourLeftStaysSignedInWithoutCallingTheServer() = runTest {
        val session = FakeSessionRepository(access = accessTokenEndingIn(2 * 3600))
        val useCase = CheckAndRefreshSessionUseCase(FakeAuthRepository { error("must not be called") }, session, now = { nowMillis })

        assertTrue(useCase())
        assertEquals("old-refresh", session.refresh)
    }

    @Test
    fun aTokenWithLessThanAnHourLeftIsRefreshed() = runTest {
        val session = FakeSessionRepository(access = accessTokenEndingIn(30 * 60))
        val useCase = CheckAndRefreshSessionUseCase(FakeAuthRepository { TokenResponse("new-access", "new-refresh") }, session, now = { nowMillis })

        assertTrue(useCase())
        assertEquals("new-access", session.access)
        assertEquals("new-refresh", session.refresh)
    }

    @Test
    fun anExpiredTokenIsRefreshedAndARefusedRefreshEndsTheSession() = runTest {
        val session = FakeSessionRepository(access = accessTokenEndingIn(-60))
        val useCase = CheckAndRefreshSessionUseCase(
            FakeAuthRepository { throw ApiException(401, "AUTH_001", "Invalid refresh token") }, session, now = { nowMillis }
        )

        assertFalse(useCase())
        assertNull(session.refresh)
    }

    @Test
    fun noStoredRefreshTokenMeansSignedOutEvenWithAFreshAccessToken() = runTest {
        val session = FakeSessionRepository(access = accessTokenEndingIn(2 * 3600), refresh = null)
        val useCase = CheckAndRefreshSessionUseCase(FakeAuthRepository { error("must not be called") }, session, now = { nowMillis })

        assertFalse(useCase())
    }
}
