package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * The app's standard secondary action, beside or under a [PrimaryLoadingButton]: the same height (58dp)
 * and shape, outlined in `PitchGreen` on the screen's background, with a readable label (the green's,
 * or [DeepCarbon] when [neutral], e.g. Back next to Next) and an optional [icon] before it. Full width
 * unless [modifier] says otherwise (e.g. a `weight` in a row). [color] takes the green's place, label and
 * border, at full strength: on a dark screen the 35% green border doesn't read (the starting team's Edit).
 */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: DrawableResource? = null,
    neutral: Boolean = false,
    color: Color? = null,
    // 58dp by default, the height of the primary button it sits beside; a secondary inside a card can be 48dp.
    height: Dp = 58.dp
) {
    val content = color ?: if (neutral) DeepCarbon else PitchGreen
    val border = color?.copy(alpha = if (enabled) 1f else 0.4f)
        ?: (if (neutral) DeepCarbon else PitchGreen).copy(alpha = if (enabled) 0.35f else 0.15f)
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(height),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = content, disabledContentColor = content.copy(alpha = 0.4f))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Preview
@Composable
private fun SecondaryButtonPreview() {
    SquadcallTheme { SecondaryButton(text = "Join with a code", onClick = {}) }
}

@Preview
@Composable
private fun SecondaryButtonNeutralPreview() {
    SquadcallTheme { SecondaryButton(text = "Back", onClick = {}, neutral = true) }
}
