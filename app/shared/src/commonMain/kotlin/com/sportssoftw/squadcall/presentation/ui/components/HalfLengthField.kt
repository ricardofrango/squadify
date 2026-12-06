package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.hint_half_length_locked
import squadcall.app.shared.generated.resources.label_half_length_minutes

/** The half lengths a match can be played with, in minutes. */
val HALF_LENGTH_OPTIONS = listOf(20, 25, 30, 40, 45)

/**
 * The half length as a choice of [HALF_LENGTH_OPTIONS], for the match form and the match's edit sheet.
 * [locked] (the game has started) shows the value without the choices, and says why it can't change.
 * The card around it, and its label, belong to the caller; the default is worked out by the caller too.
 */
@Composable
fun HalfLengthField(
    value: Int,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    locked: Boolean = false
) {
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
            onSelected = onPick
        )
    }
}

@Preview
@Composable
private fun HalfLengthFieldPreview() {
    SquadcallTheme {
        HalfLengthField(value = 30, onPick = {}, modifier = Modifier.padding(16.dp))
    }
}

@Preview
@Composable
private fun HalfLengthFieldLockedPreview() {
    SquadcallTheme {
        HalfLengthField(value = 40, onPick = {}, locked = true, modifier = Modifier.padding(16.dp))
    }
}
