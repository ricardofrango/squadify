package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.window.core.layout.WindowSizeClass
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground

/**
 * A banner ad for the space a screen shows (the coach app's Free plan, REQUIREMENTS §5c), set by the coach
 * app: it draws the ad, or nothing on a plan without ads. Null in the clubs app, which has none.
 */
val LocalAdBanner = staticCompositionLocalOf<(@Composable (spaceId: String?) -> Unit)?> { null }

/**
 * The ad slot of every screen after sign-in but the live game (the developer, 2026-12-21), for the space it
 * shows ([LocalShownSpace]); a screen that doesn't know its space passes null and the coach app uses the last
 * space shown. Fixed at the bottom, never in the scroll: under the content, or above the screen's buttons
 * ([AdOverBar]). Not on a window under 480dp tall (a phone lying down), which has no height to spare, nor
 * while the keyboard is open, so a form keeps its room to type. [alone]: nothing under it, so it keeps clear
 * of the navigation bar itself; above a bar, the bar does.
 */
@Composable
fun AdBanner(spaceId: String? = LocalShownSpace.current, alone: Boolean = false) {
    val banner = LocalAdBanner.current ?: return
    if (!currentWindowAdaptiveInfoV2().windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)) return
    // The keyboard's inset rather than WindowInsets.isImeVisible, which the desktop target doesn't have.
    if (WindowInsets.ime.getBottom(LocalDensity.current) > 0) return
    Box(Modifier.fillMaxWidth().background(ScreenBackground).then(if (alone) Modifier.safeBottomPadding() else Modifier)) {
        banner(spaceId)
    }
}

/**
 * A Scaffold's `bottomBar` with the ad banner on top: the banner, then [bar] (the screen's buttons); with no
 * buttons to show (null), the banner alone, clear of the navigation bar.
 */
@Composable
fun AdOverBar(bar: (@Composable () -> Unit)?) {
    Column {
        AdBanner(alone = bar == null)
        bar?.invoke()
    }
}
