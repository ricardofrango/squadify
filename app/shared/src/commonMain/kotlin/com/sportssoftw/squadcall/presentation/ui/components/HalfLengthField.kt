package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.a11y_default_suffix
import squadcall.app.shared.generated.resources.btn_reset_default
import squadcall.app.shared.generated.resources.hint_half_length_default_for
import squadcall.app.shared.generated.resources.hint_half_length_default_futsal
import squadcall.app.shared.generated.resources.hint_half_length_locked
import squadcall.app.shared.generated.resources.label_half_length_minutes

/** The half lengths a match can be played with, in minutes. */
val HALF_LENGTH_OPTIONS = listOf(20, 25, 30, 40, 45)

/** The line under the control: the sport's or the age group's default. */
@Composable
fun defaultHalfLengthHint(sport: SportType, ageGroupName: String): String =
    if (sport == SportType.FUTSAL) stringResource(Res.string.hint_half_length_default_futsal)
    else stringResource(Res.string.hint_half_length_default_for, ageGroupName)

/**
 * The half length as a choice of [HALF_LENGTH_OPTIONS], for the match form and the match's edit sheet.
 * [value] is the one in use and [defaultValue] the one the sport and age group give; a value other than
 * the default gets a reset. [locked] (the game has started) shows the value without the choices.
 * The card around it, and its label, belong to the caller.
 */
@Composable
fun HalfLengthField(
    value: Int,
    defaultValue: Int,
    hint: String,
    onPick: (Int) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    locked: Boolean = false
) {
    val changed = value != defaultValue
    Column(modifier.fillMaxWidth()) {
        if (locked) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(Color(0xFFF5F5F5), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🔒", color = DeepCarbon.copy(alpha = 0.5f))
                Text(
                    stringResource(Res.string.label_half_length_minutes, value),
                    modifier = Modifier.padding(start = 10.dp),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color(0xFF424242)
                )
            }
            Text(
                stringResource(Res.string.hint_half_length_locked),
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF616161)
            )
            return@Column
        }

        ChoiceSegments(
            options = HALF_LENGTH_OPTIONS,
            selected = value,
            label = { it.toString() },
            onSelected = onPick,
            defaultOption = defaultValue,
            defaultSuffix = stringResource(Res.string.a11y_default_suffix)
        )
        // Hint row: the default's dot leads the hint while the value differs from it; the reset sits on the right.
        Row(
            Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (changed) {
                    Box(Modifier.size(5.dp).background(PitchGreen, CircleShape))
                    Box(Modifier.size(6.dp))
                }
                Text(hint, style = MaterialTheme.typography.bodySmall, color = Color(0xFF616161))
            }
            if (changed) {
                Text(
                    stringResource(Res.string.btn_reset_default),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onReset)
                        .padding(horizontal = 8.dp)
                        .padding(vertical = 14.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = PitchGreen
                )
            }
        }
    }
}

@Preview
@Composable
private fun HalfLengthFieldDefaultPreview() {
    SquadcallTheme {
        HalfLengthField(value = 30, defaultValue = 30, hint = "Predefinida para Sub-13", onPick = {}, onReset = {}, modifier = Modifier.padding(16.dp))
    }
}

@Preview
@Composable
private fun HalfLengthFieldChangedPreview() {
    SquadcallTheme {
        HalfLengthField(value = 40, defaultValue = 30, hint = "Predefinida para Sub-13", onPick = {}, onReset = {}, modifier = Modifier.padding(16.dp))
    }
}

@Preview
@Composable
private fun HalfLengthFieldLockedPreview() {
    SquadcallTheme {
        HalfLengthField(value = 40, defaultValue = 30, hint = "", onPick = {}, onReset = {}, locked = true, modifier = Modifier.padding(16.dp))
    }
}
