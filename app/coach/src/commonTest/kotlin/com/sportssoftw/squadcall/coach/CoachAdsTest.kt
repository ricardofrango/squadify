package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.domain.CoachAds
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.model.SpacePlan
import com.sportssoftw.squadcall.model.SportType
import kotlin.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// The banner's unit: the feature flags' unit (AD_BANNER_UNIT_ID_ANDROID) wins over the app's build, and the build's
// is the fallback, so a unit can change without a release and the app still shows ads when the flags give none.
class CoachAdsTest {
    @Test
    fun theBuildsUnitIsUsedWhenTheFlagsGiveNone() {
        val ads = CoachAds { null }
        ads.buildBannerUnitId = "build-unit"
        assertEquals("build-unit", ads.bannerUnitId)
    }

    @Test
    fun theFlagsUnitWinsOverTheBuilds() {
        val ads = CoachAds { "flag-unit" }
        ads.buildBannerUnitId = "build-unit"
        assertEquals("flag-unit", ads.bannerUnitId)
    }

    @Test
    fun aBlankFlagFallsBackToTheBuild() {
        val ads = CoachAds { "  " }
        ads.buildBannerUnitId = "build-unit"
        assertEquals("build-unit", ads.bannerUnitId)
    }

    @Test
    fun noUnitWhenNeitherSetsOne() {
        assertNull(CoachAds().bannerUnitId)
    }

    // Which space a screen's banner is for (the developer, 2026-12-21): its own when it knows it, else the last
    // space a screen showed (a form opened from a team is the team's space), else Home's.

    private fun space(id: String, owner: Boolean = false) = SpaceAgeGroups(
        Club(id = id, name = id, status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL),
        isOwner = owner, ageGroups = emptyList(), plan = SpacePlan("FREE"), showsAds = true
    )

    @Test
    fun aScreenThatKnowsItsSpaceUsesIt() {
        val ads = CoachAds().apply { remember(listOf(space("mine", owner = true), space("anas"))) }
        assertEquals("anas", ads.bannerSpace("anas"))
    }

    @Test
    fun aScreenWithoutItsSpaceUsesTheLastSpaceShown() {
        val ads = CoachAds().apply { remember(listOf(space("mine", owner = true), space("anas"))) }
        ads.bannerSpace("anas")
        assertEquals("anas", ads.bannerSpace(null))
    }

    @Test
    fun beforeAnySpaceIsShownItIsHomesSpace() {
        val ads = CoachAds().apply { remember(listOf(space("anas"), space("mine", owner = true))) }
        assertEquals("mine", ads.bannerSpace(null))
    }

    @Test
    fun aSpaceNoLongerListedIsForgotten() {
        val ads = CoachAds().apply { remember(listOf(space("mine", owner = true), space("anas"))) }
        ads.bannerSpace("anas")
        // Left or deleted: the next load no longer lists it, so the screens fall back to Home's space.
        ads.remember(listOf(space("mine", owner = true)))
        assertEquals("mine", ads.bannerSpace(null))
    }

    @Test
    fun noSpaceBeforeTheSpacesLoad() {
        assertNull(CoachAds().bannerSpace(null))
    }
}
