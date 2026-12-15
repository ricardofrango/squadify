package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon

/**
 * A round, outlined 56dp step button beside a value ("−1" / "+1", "−" / "+"): the live clock correction and the
 * substitution-minute sheet. [dark]: white ink on a dark sheet; otherwise [DeepCarbon] on a light one. Disabled
 * at the end of a range, it fades.
 */
@Composable
fun RoundStepButton(label: String, onClick: () -> Unit, enabled: Boolean = true, dark: Boolean = true) {
    val ink = if (dark) Color.White else DeepCarbon
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = ink.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, ink.copy(alpha = if (enabled) 0.25f else 0.1f)),
        modifier = Modifier.size(56.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = if (enabled) ink else ink.copy(alpha = 0.3f), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Preview
@Composable
private fun RoundStepButtonLightPreview() {
    RoundStepButton("+", onClick = {}, dark = false)
}
