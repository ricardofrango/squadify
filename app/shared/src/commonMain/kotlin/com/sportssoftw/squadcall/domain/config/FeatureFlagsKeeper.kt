package com.sportssoftw.squadcall.domain.config

import com.sportssoftw.squadcall.model.FeatureFlags

/** Where the last flags the server sent are kept between runs, for a start with no connection (TECHNICAL_DECISIONS §95). */
interface FeatureFlagsKeeper {
    fun read(): FeatureFlags?
    fun write(flags: FeatureFlags?)
}

/** The flags request got no answer because there is no connection (not a refusal, not an answer the app can't read). */
class NoConnectionException(cause: Throwable) : Exception(cause.message ?: "No connection", cause)
