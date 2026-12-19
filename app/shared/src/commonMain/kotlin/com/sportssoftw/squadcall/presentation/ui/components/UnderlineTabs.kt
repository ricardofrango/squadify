package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SectionBorderColor

/** Stretches the layout past its parent's horizontal padding by [by] on each side, to run edge to edge. */
fun Modifier.bleedHorizontally(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val width = constraints.maxWidth + extra * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

/** One tab of an [UnderlineTabRow]: its label and, when there is something to count, a small pill. */
data class UnderlineTab(val label: String, val count: String? = null)

/**
 * Tabs inside a white section: equal widths, the selected one in bold with a green underline and its
 * count pill tinted. For a screen's own sections (the match's Details, Call-up, Opponent), where the
 * shared bottom bar and rail don't fit.
 */
@Composable
fun UnderlineTabRow(
    tabs: List<UnderlineTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    flat: Boolean = false
) {
    val divider = DeepCarbon.copy(alpha = 0.12f)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = if (flat) RectangleShape else RoundedCornerShape(16.dp),
        color = Color.White,
        border = if (flat) null else BorderStroke(1.dp, SectionBorderColor)
    ) {
        // Flat: a bar across the screen with a hairline underneath, as the design's phone tabs.
        Row(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    if (flat) drawLine(divider, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
                },
            horizontalArrangement = Arrangement.Center
        ) {
            tabs.forEachIndexed { index, tab ->
                val isSelected = index == selected
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clickable(role = Role.Tab) { onSelect(index) }
                        .semantics { this.selected = isSelected },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tab.label,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium),
                            color = if (isSelected) DeepCarbon else DeepCarbon.copy(alpha = 0.62f),
                            maxLines = 1,
                            softWrap = false,
                        )
                        tab.count?.let {
                            Spacer(Modifier.width(4.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSelected) PitchGreen.copy(alpha = 0.1f) else DeepCarbon.copy(alpha = 0.10f)
                            ) {
                                Text(
                                    it,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isSelected) PitchGreen else DeepCarbon.copy(alpha = 0.62f)
                                )
                            }
                        }
                    }
                    if (isSelected) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(PitchGreen)
                        )
                    }
                }
            }
        }
    }
}
