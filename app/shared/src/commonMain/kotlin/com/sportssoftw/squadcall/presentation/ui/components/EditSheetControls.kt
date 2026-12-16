package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.painterResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.ic_back
import squadcall.app.shared.generated.resources.ic_chevron_right

// The controls of the Edit goal / Edit card sheet (TECHNICAL_DECISIONS §101), drawn from the design canvas: a field
// row that opens a picker, a player's row in that picker, and the back arrow. Dark on the live console, light after the game.

/** The sheet's colours: [dark] is the live console's sheet. */
internal class SheetInk(val dark: Boolean) {
    val sheet: Color = if (dark) CarbonGray else Color.White
    val text: Color = if (dark) Color.White else DeepCarbon
    val muted: Color = text.copy(alpha = 0.62f)
    val hairline: Color = if (dark) Color.White.copy(alpha = 0.10f) else CarbonGray.copy(alpha = 0.10f)
    val error: Color = if (dark) ErrorOnDark else ErrorOnLight
    val badgeBackground: Color = if (dark) Color(0x472E7D32) else Color(0x242E7D32)
    val badgeText: Color = if (dark) Color(0xFFA5D6A7) else Color(0xFF1B5E20)
}

/**
 * One field of the sheet, a 56dp row under a hairline: its [label] small and the [value] under it (bold; regular and
 * muted when it's the "none" choice, [none]), and a chevron: it opens the picker for it.
 */
@Composable
internal fun PickerFieldRow(label: String, value: String, none: Boolean, onClick: () -> Unit, ink: SheetInk, modifier: Modifier = Modifier, enabled: Boolean = true, disabledReason: String? = null) {
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink.hairline))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .alpha(if (enabled) 1f else 0.45f)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { if (!enabled && disabledReason != null) stateDescription = disabledReason }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, color = ink.muted, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium))
                Text(
                    value,
                    color = if (none) ink.muted else ink.text,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = if (none) FontWeight.Normal else FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(painterResource(Res.drawable.ic_chevron_right), contentDescription = null, tint = ink.muted, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * One choice of a picker, a 56dp row under a hairline: a 32dp badge (the player's photo, else their shirt number or
 * initials, [badgeText]), the [name] (regular and muted for the "none" choice, [none]), a line under it ([sub]: why
 * it can't be picked) and a radio. [enabled] false: dimmed, not tappable.
 */
@Composable
internal fun PlayerChoiceRow(
    name: String,
    badgeText: String,
    photoUrl: String?,
    selected: Boolean,
    onClick: () -> Unit,
    ink: SheetInk,
    modifier: Modifier = Modifier,
    sub: String? = null,
    none: Boolean = false,
    enabled: Boolean = true
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .alpha(if (enabled) 1f else 0.45f)
                .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
                .semantics(mergeDescendants = true) {
                    role = Role.RadioButton
                    this.selected = selected
                    if (!enabled) disabled()
                }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (none) {
                Box(Modifier.size(32.dp).background(ink.hairline, CircleShape), contentAlignment = Alignment.Center) {
                    Text(badgeText, color = ink.muted, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Black))
                }
            } else {
                PersonPhoto(
                    photoUrl = photoUrl,
                    initials = badgeText,
                    size = 32.dp,
                    background = ink.badgeBackground,
                    initialsColor = ink.badgeText,
                    initialsStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Black, fontFeatureSettings = "tnum")
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    color = if (none) ink.muted else ink.text,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = if (none) FontWeight.Normal else FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (sub != null) Text(sub, color = ink.muted, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp))
            }
            Box(
                Modifier.size(20.dp).border(2.dp, if (selected) ink.text else ink.text.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) Box(Modifier.size(10.dp).background(ink.text, CircleShape))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink.hairline))
    }
}

/** The 48dp back arrow at the left of a sheet's title, to leave a picker. */
@Composable
internal fun SheetBackButton(description: String, onClick: () -> Unit, ink: SheetInk, modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp).clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(Res.drawable.ic_back), contentDescription = description, tint = ink.text, modifier = Modifier.size(24.dp))
    }
}

@Preview
@Composable
private fun EditSheetControlsDarkPreview() {
    val ink = SheetInk(dark = true)
    SquadcallTheme {
        Column(Modifier.background(ink.sheet).padding(20.dp)) {
            PickerFieldRow("Scorer", "Gonçalo Pires", none = false, onClick = {}, ink = ink)
            PickerFieldRow("Assist", "No assist", none = true, onClick = {}, ink = ink)
            PlayerChoiceRow("No scorer", "–", null, selected = false, onClick = {}, ink = ink, none = true)
            PlayerChoiceRow("Gonçalo Pires", "10", null, selected = true, onClick = {}, ink = ink)
            PlayerChoiceRow("Lucas Mota", "14", null, selected = false, onClick = {}, ink = ink, sub = "comes on at 34'", enabled = false)
            SheetBackButton("Back", {}, ink)
        }
    }
}

@Preview
@Composable
private fun EditSheetControlsLightPreview() {
    val ink = SheetInk(dark = false)
    SquadcallTheme {
        Column(Modifier.background(ink.sheet).padding(20.dp)) {
            PickerFieldRow("Scorer", "Gonçalo Pires", none = false, onClick = {}, ink = ink)
            PlayerChoiceRow("Gonçalo Pires", "10", null, selected = true, onClick = {}, ink = ink)
            PlayerChoiceRow("Tiago Ramos", "8", null, selected = false, onClick = {}, ink = ink, sub = "went off at 28'", enabled = false)
        }
    }
}
