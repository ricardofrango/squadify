package com.sportssoftw.squadcall.presentation.ui.livematch

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals

class PitchZoneMoveTest {

    @Test
    fun theFingerPicksTheNumberOfPositionsBeforeIt() {
        // One position: its centre is half way, so left of that is first and right of it last.
        assertEquals(0, zoneInsertIndex(1, 0.2f))
        assertEquals(1, zoneInsertIndex(1, 0.8f))
        // Two positions at 25% and 75%.
        assertEquals(0, zoneInsertIndex(2, 0.1f))
        assertEquals(1, zoneInsertIndex(2, 0.5f))
        assertEquals(2, zoneInsertIndex(2, 0.9f))
        // Three, at 17%, 50% and 83%.
        assertEquals(3, zoneInsertIndex(3, 0.99f))
        assertEquals(0, zoneInsertIndex(3, 0.0f))
    }

    @Test
    fun aZoneWithNoOneLeftTakesTheFirstPlace() {
        assertEquals(0, zoneInsertIndex(0, 0.7f))
    }

    @Test
    fun acrossTheBandIsOurLeftToOurRight() {
        // Upright, our left is the left of the screen.
        val upright = Rect(0f, 100f, 400f, 300f)
        assertEquals(0.25f, acrossFraction(upright, Offset(100f, 150f), horizontal = false, ourGoalAtStart = true))
        // Lying down with our goal at the start, our left is the top; with it at the end the pitch is turned round.
        val lying = Rect(100f, 0f, 300f, 200f)
        assertEquals(0.25f, acrossFraction(lying, Offset(150f, 50f), horizontal = true, ourGoalAtStart = true))
        assertEquals(0.75f, acrossFraction(lying, Offset(150f, 50f), horizontal = true, ourGoalAtStart = false))
    }

    @Test
    fun aFingerBeyondTheBandIsAtItsEdge() {
        val band = Rect(0f, 100f, 400f, 300f)
        assertEquals(0f, acrossFraction(band, Offset(-30f, 150f), horizontal = false, ourGoalAtStart = true))
        assertEquals(1f, acrossFraction(band, Offset(500f, 150f), horizontal = false, ourGoalAtStart = true))
    }
}
