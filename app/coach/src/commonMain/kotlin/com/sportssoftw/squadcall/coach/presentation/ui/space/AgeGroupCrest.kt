package com.sportssoftw.squadcall.coach.presentation.ui.space

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.AGE_GROUP_CLUB_SEPARATOR
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.ageGroupClubName
import com.sportssoftw.squadcall.presentation.ui.components.ClubCrest

// The coach app names an age group after the club it plays for, "{club} - Sub N" (the age-group wizard),
// and gives it that club's crest (`AgeGroup.logoUrl`). There's no club of its own: its name is the part of
// the age group's name before " - ".

/** The club an age group plays for: its name's part before " - " ("Povoense - Sub 11"), or null. */
fun clubNameOf(ageGroup: AgeGroup): String? = ageGroupClubName(ageGroup.name)

/** "Povoense - Sub 11" for [clubName] and [ageGroupName] ("Sub 11"). */
fun ageGroupNameFor(clubName: String, ageGroupName: String): String = "${clubName.trim()}$AGE_GROUP_CLUB_SEPARATOR$ageGroupName"

/**
 * An age group's crest: its club's image, or the club's initials on the club's colour until it has one
 * (the age group's own name's, when it isn't named after a club).
 */
@Composable
fun AgeGroupCrest(ageGroup: AgeGroup, size: Dp = 40.dp) {
    val club = clubNameOf(ageGroup) ?: ageGroup.name
    ClubCrest(club, ageGroup.logoUrl, size)
}
