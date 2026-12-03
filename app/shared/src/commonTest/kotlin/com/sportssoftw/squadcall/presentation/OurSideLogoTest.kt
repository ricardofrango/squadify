package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.domain.config.AppFeatures
import com.sportssoftw.squadcall.presentation.ui.components.ourSideLogoUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// Our side of a game: the age group's crest in the coach app, the club's logo in the clubs app (§57, §72).
class OurSideLogoTest {
    private val clubs = AppFeatures(training = true, seasons = true, photos = true, clubMembers = true)
    private val coach = AppFeatures(training = true, seasons = false, photos = true, clubMembers = false, spaces = true)
    private val crest = "/age-groups/ag1/logo/a.png"
    private val clubLogo = "/clubs/c1/logo/b.png"

    @Test
    fun theCoachAppShowsTheCrest() {
        assertEquals(crest, ourSideLogoUrl(coach, crest, clubLogo))
    }

    @Test
    fun theCoachAppNeverShowsTheSpacesLogo() {
        // Without a crest, initials: a space's logo isn't a team.
        assertNull(ourSideLogoUrl(coach, null, clubLogo))
    }

    @Test
    fun theClubsAppShowsTheClubsLogo() {
        assertEquals(clubLogo, ourSideLogoUrl(clubs, crest, clubLogo))
    }
}
