package com.sportssoftw.squadcall.presentation.navigation

// No address bar to sync on Desktop.
actual suspend fun AppNavigator.bindToBrowserHistoryIfWeb(accepts: (Screen) -> Boolean) = Unit

actual fun initialDeepLinkRouteOrNull(): String? = null
