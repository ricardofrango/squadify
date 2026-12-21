package com.sportssoftw.squadcall.coach.domain

import com.sportssoftw.squadcall.model.SpaceAgeGroups
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Ads on the Free plan (REQUIREMENTS §5c): a banner on every screen after sign-in but the live game, for a
 * space whose plan has them ([bannerSpace] says which space a screen is for). Which spaces do is the coach
 * server's (`SpaceAgeGroups.showsAds`), kept here with each load of the spaces ([remember]); the app decides no plan rule itself.
 * Ads only load once the consent form has been answered and the ads SDK has started ([canRequestAds]),
 * which the platform sets (`AdsConsentEffect`); the form is only asked for once a space has ads.
 */
class CoachAds(
    /** The unit the server's feature flags give (the app's FeatureFlagsStore), or null. */
    private val remoteBannerUnitId: () -> String? = { null },
) {
    /** The spaces whose screens show a banner. */
    val spacesWithAds = MutableStateFlow<Set<String>>(emptySet())

    /** The space Home stands for: the coach's own, else the first they're in. */
    val homeSpaceId = MutableStateFlow<String?>(null)

    /** Consent answered (or not needed) and the ads SDK started. */
    val canRequestAds = MutableStateFlow(false)

    /** Whether the user must be able to change their consent (the EU and UK): the menu's Privacy options. */
    val privacyOptionsRequired = MutableStateFlow(false)

    /** The banner's ad unit set by the app's build (Google's test unit until the real one), used when the flags give none. */
    var buildBannerUnitId: String? = null

    /** The Free plan's banner unit: the server's, from the feature flags, else this build's. */
    val bannerUnitId: String?
        get() = remoteBannerUnitId()?.takeIf { it.isNotBlank() } ?: buildBannerUnitId

    /** The space the last screen that knew its own showed; forgotten once the spaces no longer list it. */
    private var lastShownSpaceId: String? = null

    fun remember(spaces: List<SpaceAgeGroups>) {
        spacesWithAds.value = spaces.filter { it.showsAds }.map { it.space.id }.toSet()
        homeSpaceId.value = (spaces.firstOrNull { it.isOwner } ?: spaces.firstOrNull())?.space?.id
        if (spaces.none { it.space.id == lastShownSpaceId }) lastShownSpaceId = null
    }

    /**
     * The space a screen's banner is for: [shownSpaceId] when the screen knows it (kept as the last one
     * shown), else the last space shown, since a screen that doesn't know it (a form, a training plan) is
     * opened from one that does; else Home's ([homeSpaceId]), for the screens opened from Home's menu.
     */
    fun bannerSpace(shownSpaceId: String?): String? {
        if (shownSpaceId != null) {
            lastShownSpaceId = shownSpaceId
            return shownSpaceId
        }
        return lastShownSpaceId ?: homeSpaceId.value
    }
}

