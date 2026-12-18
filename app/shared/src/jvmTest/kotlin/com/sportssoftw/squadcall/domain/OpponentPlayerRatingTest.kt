package com.sportssoftw.squadcall.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpponentPlayerRatingTest {

    @Test
    fun `a point or a comma is the decimal mark, and the value is 0 to 10 with one decimal place`() {
        assertEquals(6.5, OpponentPlayerRating.parse("6.5"))
        assertEquals(6.5, OpponentPlayerRating.parse("6,5"))
        assertEquals(7.0, OpponentPlayerRating.parse(" 7 "))
        assertEquals(0.0, OpponentPlayerRating.parse("0"))
        assertEquals(10.0, OpponentPlayerRating.parse("10"))
    }

    @Test
    fun `text that is not a rating from 0 to 10 with one decimal place is refused`() {
        assertNull(OpponentPlayerRating.parse(""))
        assertNull(OpponentPlayerRating.parse("abc"))
        assertNull(OpponentPlayerRating.parse("10.1"))
        assertNull(OpponentPlayerRating.parse("-1"))
        assertNull(OpponentPlayerRating.parse("6.25"))
        assertNull(OpponentPlayerRating.parse("NaN"))
    }

    @Test
    fun `a rating is shown with one decimal place`() {
        assertEquals("6.5", OpponentPlayerRating.format(6.5))
        assertEquals("7.0", OpponentPlayerRating.format(7.0))
        assertEquals("10.0", OpponentPlayerRating.format(10.0))
        assertEquals("0.0", OpponentPlayerRating.format(0.0))
    }
}
