package com.sportssoftw.squadcall.coach.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.sportssoftw.squadcall.coach.CoachApp
import com.sportssoftw.squadcall.coach.di.initCoachKoin
import com.sportssoftw.squadcall.data.config.DefaultAppConfig

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    // The container's API_BASE_URL wins; the build's address is the fallback (e.g. local development). The web
    // has no platform or build number, so the server's version gate doesn't apply to it (AppConfig).
    val appConfig = DefaultAppConfig(
        baseUrl = runtimeApiBaseUrl()?.takeIf { it.isNotBlank() } ?: SquadcallBuildConfig.BASE_URL,
        isDebug = SquadcallBuildConfig.IS_DEBUG
    )
    // The Free plan's banner on the web is the server's web unit (AD_BANNER_UNIT_ID_WEB), not the Android one.
    initCoachKoin(appConfig = appConfig, bannerUnitIdOf = { it.adBannerUnitIdWeb })

    ComposeViewport {
        CoachApp()
    }
}
