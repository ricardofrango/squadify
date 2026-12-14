package com.sportssoftw.squadcall.data.remote

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException

/** What counts as "no connection" for the flags at start (TECHNICAL_DECISIONS §95): only a request that got no answer. */
class NoConnectionTest {
    private class UnknownHostException : Exception("host")

    @Test
    fun aRequestThatGotNoAnswerIsNoConnection() {
        assertTrue(IOException("down").isNoConnection())
        assertTrue(NetworkException(Error("Fail to fetch")).isNoConnection())
        assertTrue(UnknownHostException().isNoConnection())
        assertTrue(RuntimeException("wrapped", IOException("down")).isNoConnection())
    }

    @Test
    fun anAnswerTheAppCannotReadOrAStatusIsNot() {
        assertFalse(SerializationException("bad json").isNoConnection())
        assertFalse(ApiException(426, "APP_001", "update").isNoConnection())
        assertFalse(ApiException(500, null, "boom").isNoConnection())
        assertFalse(IllegalStateException("other").isNoConnection())
    }
}
