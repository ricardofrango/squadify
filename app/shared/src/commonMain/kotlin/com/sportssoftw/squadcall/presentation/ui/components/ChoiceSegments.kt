package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme

/**
 * One choice out of a few, as equal segments in one outlined bar: the selected one filled with the
 * club's accent (PitchGreen), each at least 48dp tall, its label centred in both directions. [selected]
 * null: none picked yet. A bar too narrow for its segments (under 280dp, or text at 200%) breaks into
 * rows of three, in the same outline. [ink]: the Change minute sheet's look (the design canvas), a bar drawn in that
 * ink on the sheet's own colour ([inkOn]): the selected segment filled with the ink, the rest transparent.
 * [enabled] false locks it. [leading]: something drawn before a segment's label (the card colour's swatch).
 */
@Composable
fun <T> ChoiceSegments(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    ink: Color? = null,
    inkOn: Color = Color.White,
    enabled: Boolean = true,
    leading: (@Composable (T) -> Unit)? = null
) {
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wrap = maxWidth < 280.dp || LocalDensity.current.fontScale >= 2f
        val rows = if (wrap) options.chunked(3) else listOf(options)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.5.dp, if (ink != null) ink.copy(alpha = if (ink == Color.White) 0.2f else 0.16f) else CarbonGray.copy(alpha = 0.16f), shape)
        ) {
            rows.forEachIndexed { rowIndex, rowOptions ->
                if (rowIndex > 0) Box(Modifier.fillMaxWidth().height(1.dp).background((ink ?: CarbonGray).copy(alpha = if (ink != null) 0.2f else 0.12f)))
                Row(Modifier.fillMaxWidth()) {
                    rowOptions.forEachIndexed { index, option ->
                        if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background((ink ?: CarbonGray).copy(alpha = if (ink != null) 0.2f else 0.12f)))
                        ChoiceSegment(
                            text = label(option),
                            isSelected = option == selected,
                            onClick = { onSelected(option) },
                            modifier = Modifier.weight(1f),
                            ink = ink,
                            inkOn = inkOn,
                            enabled = enabled,
                            leading = leading?.let { draw -> { draw(option) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceSegment(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    ink: Color? = null,
    inkOn: Color = Color.White,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .background(if (ink != null) (if (isSelected) ink else Color.Transparent) else if (isSelected) PitchGreen else Color.White)
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = isSelected
                contentDescription = text
            }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            leading?.invoke()
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                    fontFeatureSettings = "tnum"
                ),
                color = if (ink != null) (if (isSelected) inkOn else ink) else if (isSelected) Color.White else DeepCarbon,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Preview
@Composable
private fun ChoiceSegmentsPreview() {
    SquadcallTheme {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ChoiceSegments(
                options = listOf(20, 25, 30, 40, 45),
                selected = 30,
                label = { it.toString() },
                onSelected = {}
            )
            ChoiceSegments(
                options = listOf(20, 25, 30, 40, 45),
                selected = 40,
                label = { it.toString() },
                onSelected = {}
            )
        }
    }
}

@Preview(widthDp = 240)
@Composable
private fun ChoiceSegmentsNarrowPreview() {
    SquadcallTheme {
        ChoiceSegments(
            options = listOf(20, 25, 30, 40, 45),
            selected = 40,
            label = { it.toString() },
            onSelected = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}
