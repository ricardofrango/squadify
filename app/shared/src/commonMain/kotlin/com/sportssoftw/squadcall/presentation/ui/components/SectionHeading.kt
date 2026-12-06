package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen

/**
 * A list section's heading: the title in small caps and, on the right, an optional green action ("+ Criar
 * equipa", "Agendar"). The row is only as tall as its text (the Games tab's spacing); the action's touch area
 * is 48dp tall and reaches 12dp to each side past the text, spilling over the gaps around the row without
 * pushing anything.
 */
@Composable
fun SectionHeading(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        StatsHeading(title, Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(
                action,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                color = PitchGreen,
                modifier = Modifier
                    .touchAreaBeyondBounds(horizontal = 12.dp, vertical = 15.dp)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 12.dp, vertical = 15.dp)
            )
        }
    }
}

/**
 * Lays the content out with its padding but reports the size without it, placed so the content stays where it
 * would be: the padding (and the touch area put on it) overflows into the space around, taking none.
 */
private fun Modifier.touchAreaBeyondBounds(horizontal: Dp, vertical: Dp): Modifier = layout { measurable, constraints ->
    val h = horizontal.roundToPx()
    val v = vertical.roundToPx()
    val placeable = measurable.measure(
        Constraints(
            minWidth = 0,
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * h else Constraints.Infinity,
            minHeight = 0,
            maxHeight = Constraints.Infinity
        )
    )
    val width = (placeable.width - 2 * h).coerceAtLeast(0)
    val height = (placeable.height - 2 * v).coerceAtLeast(0)
    layout(width, height) { placeable.place(-h, -v) }
}
