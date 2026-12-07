package com.sportssoftw.squadcall.coach.presentation.ads

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.coach.domain.CoachAds
import org.koin.compose.koinInject

// Compose for Web draws the whole app into one canvas, so an ad can't be a composable: AdSense's banner is a
// real element, placed by the page (index.html's window.squadcallAds) over the rectangle this composable is
// given, and moved with it. The page holds the publisher id and the test flag (config.js, from the deploy).

/** The height the banner's rectangle is given: AdSense's horizontal banner. */
private const val BANNER_HEIGHT = 100

private var adKeys = 0

/**
 * The web's banner: an AdSense unit ([adUnitId] is its slot) in the rectangle this composable lays out. It's
 * removed when the screen leaves it, so it never outlives the screen that asked for it.
 */
@Composable
actual fun PlatformAdBanner(adUnitId: String) {
    val key = remember { adKeys++ }
    Box(
        Modifier.fillMaxWidth().height(BANNER_HEIGHT.dp).onGloballyPositioned { coordinates ->
            val at = coordinates.positionInWindow()
            val size = coordinates.size
            placeAd(key, at.x.toDouble(), at.y.toDouble(), size.width.toDouble(), size.height.toDouble(), adUnitId)
        }
    )
    DisposableEffect(key) { onDispose { removeAd(key) } }
}

/** The page's consent banner (Google's "Privacy & messaging") runs itself and holds the ads until answered. */
@Composable
actual fun AdsConsentEffect() {
    val ads = koinInject<CoachAds>()
    LaunchedEffect(Unit) { ads.canRequestAds.value = true }
}

/** Shown only where the page says the visitor is in a region that must be able to change consent (EU, UK). */
@Composable
actual fun rememberPrivacyOptions(): (() -> Unit)? {
    val required = remember { privacyOptionsRequired() }
    return if (required) ({ showPrivacyOptions() }) else null
}

private fun placeAd(key: Int, x: Double, y: Double, width: Double, height: Double, slot: String): Unit =
    js("window.squadcallAds && window.squadcallAds.place(key, x, y, width, height, slot)")

private fun removeAd(key: Int): Unit = js("window.squadcallAds && window.squadcallAds.remove(key)")

private fun privacyOptionsRequired(): Boolean = js("!!(window.squadcallAds && window.squadcallAds.privacyOptionsRequired())")

private fun showPrivacyOptions(): Unit = js("window.squadcallAds && window.squadcallAds.showPrivacyOptions()")
