package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.data.cache.userIdOf
import com.sportssoftw.squadcall.domain.repository.SessionRepository
import com.sportssoftw.squadcall.domain.repository.UiPreferencesRepository
import com.sportssoftw.squadcall.domain.service.PushTokenProvider

/**
 * Fetches this device's current push token (if any -- null on every platform but Android for now, see
 * [PushTokenProvider]) and registers it. Called right after establishing a session -- [LoginViewModel]
 * on a fresh login, [SplashViewModel] on an existing session confirmed still valid -- both need the
 * exact same "get the token, register it, don't let a failure block what the user is actually doing"
 * behavior, so it's one shared use case rather than duplicated in each. Best-effort: a missing token or
 * a failed registration call is swallowed, never surfaced to the caller, same reasoning as
 * `EmailService` (TECHNICAL_DECISIONS.md) -- push delivery is a nice-to-have, not something that should
 * ever block login or session restore.
 *
 * The token and the user it was registered for are remembered on the device, so a session restore
 * (`force = false`) sends the call only when either is different (TECHNICAL_DECISIONS §94: the same call on
 * every launch changes nothing on the server). A login always sends it (`force = true`): the server may have
 * dropped the token when the user signed out. A failed call isn't remembered, so the next launch tries again.
 */
class RegisterCurrentFcmTokenUseCase(
    private val pushTokenProvider: PushTokenProvider,
    private val registerFcmTokenUseCase: RegisterFcmTokenUseCase,
    private val sessionRepository: SessionRepository,
    private val preferences: UiPreferencesRepository
) {
    suspend operator fun invoke(force: Boolean = false) {
        try {
            val token = pushTokenProvider.getCurrentToken() ?: return
            val registered = "${sessionRepository.getToken()?.let(::userIdOf)}|$token"
            if (!force && preferences.get(KEY_REGISTERED) == registered) return
            registerFcmTokenUseCase(token)
            preferences.set(KEY_REGISTERED, registered)
        } catch (e: Exception) {
            // Best-effort -- see class doc.
        }
    }

    private companion object {
        const val KEY_REGISTERED = "fcm_registered"
    }
}
