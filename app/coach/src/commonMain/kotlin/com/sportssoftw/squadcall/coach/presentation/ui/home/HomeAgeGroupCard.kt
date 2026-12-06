package com.sportssoftw.squadcall.coach.presentation.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.coach.presentation.ui.space.AgeGroupCrest
import com.sportssoftw.squadcall.coach.presentation.ui.space.bornYears
import com.sportssoftw.squadcall.coach.presentation.ui.space.nextGameDate
import com.sportssoftw.squadcall.coach.presentation.ui.space.teamsLine
import com.sportssoftw.squadcall.presentation.ui.components.OpenItemsCountBadge
import com.sportssoftw.squadcall.presentation.ui.components.SectionBorder
import com.sportssoftw.squadcall.presentation.ui.components.SectionShape
import com.sportssoftw.squadcall.presentation.ui.components.displayName
import com.sportssoftw.squadcall.presentation.ui.theme.Amber
import com.sportssoftw.squadcall.presentation.ui.theme.AmberText
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.DeepGreen
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.coach.generated.resources.Res
import squadcall.app.coach.generated.resources.btn_see_plans_row
import squadcall.app.coach.generated.resources.home_locked
import squadcall.app.coach.generated.resources.home_locked_own
import squadcall.app.coach.generated.resources.home_locked_shared
import squadcall.app.coach.generated.resources.home_locked_shared_no_owner
import squadcall.app.coach.generated.resources.home_yours
import squadcall.app.coach.generated.resources.ic_crown
import squadcall.app.coach.generated.resources.space_details_born
import squadcall.app.coach.generated.resources.space_details_next_game
import squadcall.app.coach.generated.resources.space_details_owned_by
import squadcall.app.shared.generated.resources.ic_account
import squadcall.app.shared.generated.resources.ic_calendar
import squadcall.app.shared.generated.resources.ic_chevron_right
import squadcall.app.shared.generated.resources.ic_lock
import squadcall.app.shared.generated.resources.Res as SharedRes

// The card's greys, as the design's (#5C5C5C, #303030).
private val SecondaryText = CarbonGray.copy(alpha = 0.72f)
private val TeamsText = CarbonGray.copy(alpha = 0.9f)

/**
 * One age group on Home (design `CoachHome.dc.html`, open items from "Escalões, espaço e assistente"): its crest
 * with "Yours" under it on the coach's own, its name, then whose a shared one is ("by {owner}"), "Locked" and how
 * many items are open there ("3 open", none at zero), its birth years and teams, then its next game, or, when the
 * server says it's locked, an amber strip saying on whose plan (its own: "See plans"). A new one has a green
 * outline and tint; locked is dimmed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeAgeGroupCard(card: HomeCard, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val item = card.item
    val locked = item.locked
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = SectionShape,
        color = if (card.isNew) PitchGreen.copy(alpha = 0.06f).compositeOver(Color.White) else Color.White,
        border = if (card.isNew) BorderStroke(2.dp, PitchGreen) else SectionBorder
    ) {
        Column {
            Row(Modifier.padding(start = 12.dp, top = 12.dp, end = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.alpha(if (locked) 0.45f else 1f)) { AgeGroupCrest(item.ageGroup, size = 48.dp) }
                    if (card.own) Pill(stringResource(Res.string.home_yours), PitchGreen.copy(alpha = 0.1f), DeepGreen, Res.drawable.ic_crown, height = 20.dp, iconSize = 12.dp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        item.ageGroup.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = if (locked) SecondaryText else DeepCarbon,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val owner = card.ownerName.takeIf { !card.own }
                    if (owner != null || locked || item.openItems > 0) FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        owner?.let { OwnerLine(stringResource(Res.string.space_details_owned_by, it)) }
                        if (locked) Pill(stringResource(Res.string.home_locked), CarbonGray.copy(alpha = 0.08f), TeamsText, SharedRes.drawable.ic_lock)
                        // The server counts none on a locked one.
                        OpenItemsCountBadge(item.openItems)
                    }
                    Text(stringResource(Res.string.space_details_born, bornYears(item.ageGroup)), style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    Text(
                        teamsLine(item.teams),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = TeamsText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    painterResource(SharedRes.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = CarbonGray.copy(alpha = 0.4f),
                    modifier = Modifier.padding(top = 14.dp).size(20.dp)
                )
            }
            val next = item.nextMatch
            if (next != null && !locked) {
                HorizontalDivider(color = CarbonGray.copy(alpha = 0.08f))
                Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(SharedRes.drawable.ic_calendar), contentDescription = null, tint = PitchGreen, modifier = Modifier.size(14.dp))
                    Text(
                        stringResource(Res.string.space_details_next_game, nextGameDate(next), next.opponentName),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = DeepGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (locked) LockStrip(card)
        }
    }
}

/**
 * The amber strip of a locked card: on the coach's own plan (named, with "See plans", where the tap goes), or on
 * the owner's. The server says only that it's locked; the app doesn't work out why.
 */
@Composable
private fun LockStrip(card: HomeCard) {
    HorizontalDivider(color = Amber.copy(alpha = 0.5f))
    Row(
        Modifier.fillMaxWidth().background(Amber.copy(alpha = 0.1f).compositeOver(Color.White)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val text = when {
            card.own -> stringResource(Res.string.home_locked_own, card.plan.displayName())
            card.ownerName != null -> stringResource(Res.string.home_locked_shared, card.ownerName)
            else -> stringResource(Res.string.home_locked_shared_no_owner)
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = AmberText, modifier = Modifier.weight(1f))
        if (card.own) {
            Text(stringResource(Res.string.btn_see_plans_row), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium), color = DeepGreen)
        }
    }
}

/** A small rounded badge: "Yours", "Locked". */
@Composable
private fun Pill(text: String, background: Color, content: Color, icon: DrawableResource? = null, height: Dp = 22.dp, iconSize: Dp = 13.dp) {
    Row(
        Modifier.height(height).clip(RoundedCornerShape(50)).background(background).padding(start = if (icon != null) 6.dp else 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        icon?.let { Icon(painterResource(it), contentDescription = null, tint = content, modifier = Modifier.size(iconSize)) }
        Text(text, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = content)
    }
}

/** "by João Pereira", with a person icon: whose age group a shared one is. */
@Composable
private fun OwnerLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(painterResource(SharedRes.drawable.ic_account), contentDescription = null, tint = SecondaryText, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = TeamsText, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A card's shape while Home first loads: a grey crest and four lines. */
@Composable
internal fun HomeSkeletonCard(modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), shape = SectionShape, color = Color.White, border = SectionBorder) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(SkeletonDark))
            Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SkeletonLine(0.72f, 15, SkeletonDark)
                SkeletonLine(0.30f, 12, SkeletonLight)
                SkeletonLine(0.45f, 12, SkeletonLight)
                SkeletonLine(0.55f, 12, SkeletonLight)
            }
        }
    }
}

private val SkeletonDark = CarbonGray.copy(alpha = 0.1f)
private val SkeletonLight = CarbonGray.copy(alpha = 0.07f)

@Composable
private fun SkeletonLine(fraction: Float, heightDp: Int, color: Color) {
    Box(Modifier.fillMaxWidth(fraction).height(heightDp.dp).clip(RoundedCornerShape(50)).background(color))
}
