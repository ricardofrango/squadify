package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.FcmTokenRepository
import com.sportssoftw.squadcall.domain.repository.SessionRepository
import com.sportssoftw.squadcall.domain.repository.UiPreferencesRepository
import com.sportssoftw.squadcall.domain.service.PushTokenProvider
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A session restore sends the device's push token only when it, or the user, is different from what was
 * last registered (TECHNICAL_DECISIONS §94); a login always sends it.
 */
class RegisterCurrentFcmTokenUseCaseTest {

    private class FakeSession(var userId: String) : SessionRepository {
        private fun jwt(): String {
            val encode = { json: String -> Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(json.encodeToByteArray()) }
            return "${encode("{}")}.${encode("{\"sub\":\"$userId\"}")}.signature"
        }
        override fun saveToken(token: String) = Unit
        override fun getToken(): String = jwt()
        override fun saveRefreshToken(token: String) = Unit
        override fun getRefreshToken(): String = "refresh"
        override fun clearSession() = Unit
    }

    private class FakePreferences : UiPreferencesRepository {
        private val values = mutableMapOf<String, String>()
        override fun get(key: String): String? = values[key]
        override fun set(key: String, value: String) { values[key] = value }
    }

    private class FakeProvider(var token: String?) : PushTokenProvider {
        override suspend fun getCurrentToken(): String? = token
    }

    private class FakeFcmTokens(var fail: Boolean = false) : FcmTokenRepository {
        val registered = mutableListOf<String>()
        override suspend fun registerToken(token: String) {
            if (fail) throw RuntimeException("offline")
            registered += token
        }
        override suspend fun removeToken(token: String) = Unit
    }

    private val session = FakeSession("u1")
    private val preferences = FakePreferences()
    private val provider = FakeProvider("token-1")
    private val tokens = FakeFcmTokens()
    private val useCase = RegisterCurrentFcmTokenUseCase(provider, RegisterFcmTokenUseCase(tokens), session, preferences)

    @Test
    fun theSameTokenForTheSameUserIsSentOnceAcrossLaunches() = runTest {
        useCase()
        useCase()
        useCase()

        assertEquals(listOf("token-1"), tokens.registered)
    }

    @Test
    fun aNewTokenIsSent() = runTest {
        useCase()
        provider.token = "token-2"
        useCase()

        assertEquals(listOf("token-1", "token-2"), tokens.registered)
    }

    @Test
    fun theSameTokenForAnotherUserIsSent() = runTest {
        useCase()
        session.userId = "u2"
        useCase()

        assertEquals(listOf("token-1", "token-1"), tokens.registered)
    }

    @Test
    fun aLoginAlwaysSendsIt() = runTest {
        useCase()
        useCase(force = true)

        assertEquals(listOf("token-1", "token-1"), tokens.registered)
    }

    @Test
    fun aFailedCallIsTriedAgainNextLaunchAndNeverThrows() = runTest {
        tokens.fail = true
        useCase()
        tokens.fail = false
        useCase()

        assertEquals(listOf("token-1"), tokens.registered)
    }

    @Test
    fun noTokenOnThePlatformSendsNothing() = runTest {
        provider.token = null
        useCase()

        assertEquals(emptyList(), tokens.registered)
    }
}
