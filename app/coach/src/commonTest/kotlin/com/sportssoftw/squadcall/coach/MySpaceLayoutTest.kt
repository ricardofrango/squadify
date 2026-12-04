package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.presentation.ui.space.mySpaceSideBySide
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// "O meu espaço": Adversários and Definições side by side only where there's room both ways; tabs otherwise.
class MySpaceLayoutTest {
    @Test
    fun sideBySideOnAWideWindowThatIsNotShort() {
        // A tablet, an unfolded foldable, desktop.
        assertTrue(mySpaceSideBySide(wide = true, short = false))
    }

    @Test
    fun aPhoneLyingDownKeepsTheTabs() {
        // Wide but under 480dp tall: the opponents' button would float over Definições.
        assertFalse(mySpaceSideBySide(wide = true, short = true))
    }

    @Test
    fun aNarrowWindowKeepsTheTabs() {
        assertFalse(mySpaceSideBySide(wide = false, short = false))
        assertFalse(mySpaceSideBySide(wide = false, short = true))
    }
}
