package com.sportssoftw.squadcall.coach.presentation.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * The browser's share sheet where it has one (navigator.share: phones, Safari, Edge), else the clipboard.
 * The clipboard is what copy always does (the invite codes' "copy").
 */
@Composable
actual fun rememberTextSharing(): TextSharing = remember { WebTextSharing }

private object WebTextSharing : TextSharing {
    override fun share(text: String) {
        if (canShare()) shareText(text) else copyText(text)
    }

    override fun copy(text: String) = copyText(text)
}

private fun canShare(): Boolean = js("typeof navigator.share === 'function'")

private fun shareText(text: String): Unit = js("{ navigator.share({ text: text }).catch(function () {}); }")

private fun copyText(text: String): Unit = js("{ if (navigator.clipboard) navigator.clipboard.writeText(text).catch(function () {}); }")
