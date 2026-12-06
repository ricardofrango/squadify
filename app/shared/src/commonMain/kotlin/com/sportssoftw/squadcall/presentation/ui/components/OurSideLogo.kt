package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.runtime.Composable
import com.sportssoftw.squadcall.domain.config.AppFeatures
import org.koin.compose.koinInject

// Our side of a game (TECHNICAL_DECISIONS §57, §72). The clubs app draws it with the club's logo; the coach
// app with the age group's crest, the club it plays for, since a coach's space is no team. Without one,
// the side shows initials.

/** The logo path for our side of a game: [ageGroupLogoUrl] with the coach app's spaces, [clubLogoUrl] otherwise. */
fun ourSideLogoUrl(features: AppFeatures, ageGroupLogoUrl: String?, clubLogoUrl: String?): String? =
    if (features.spaces) ageGroupLogoUrl else clubLogoUrl

/** [ourSideLogoUrl] with this app's [AppFeatures]. */
@Composable
fun ourSideLogoUrl(ageGroupLogoUrl: String?, clubLogoUrl: String?): String? =
    ourSideLogoUrl(koinInject<AppFeatures>(), ageGroupLogoUrl, clubLogoUrl)
