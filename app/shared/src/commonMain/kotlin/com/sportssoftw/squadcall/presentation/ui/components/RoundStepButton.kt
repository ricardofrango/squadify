package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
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
 *
 * The defaults are the clock correction's look. The Change minute sheet (the design canvas) passes [size] 64dp
 * and a drawn [symbol] (a 28dp "−" or "+", stroke 2.4dp, content description [description]) instead of a text
 * [label]; its disabled end fades the whole button to 35%.
 */
@Composable
fun RoundStepButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    dark: Boolean = true,
    size: Dp = 56.dp,
    symbol: StepSymbol? = null,
    description: String? = null
) {
    val ink = if (dark) Color.White else DeepCarbon
    if (symbol == null) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            color = ink.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, ink.copy(alpha = if (enabled) 0.25f else 0.1f)),
            modifier = Modifier.size(size)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(label, color = if (enabled) ink else ink.copy(alpha = 0.3f), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            }
        }
        return
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = Color.Transparent,
        border = BorderStroke(1.5.dp, ink.copy(alpha = if (dark) 0.28f else 0.22f)),
        modifier = Modifier.size(size).alpha(if (enabled) 1f else 0.35f).semantics { description?.let { contentDescription = it } }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(28.dp)) {
                val unit = this.size.width / 24f
                val stroke = 2.4.dp.toPx()
                drawLine(ink, Offset(5 * unit, 12 * unit), Offset(19 * unit, 12 * unit), stroke, StrokeCap.Round)
                if (symbol == StepSymbol.Plus) drawLine(ink, Offset(12 * unit, 5 * unit), Offset(12 * unit, 19 * unit), stroke, StrokeCap.Round)
            }
        }
    }
}

/** A drawn glyph for [RoundStepButton]. */
enum class StepSymbol { Minus, Plus }

@Preview
@Composable
private fun RoundStepButtonLightPreview() {
    RoundStepButton("+", onClick = {}, dark = false)
}
