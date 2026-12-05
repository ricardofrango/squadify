package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
 * club's accent (PitchGreen), each at least 48dp tall. [defaultOption] is marked with a dot under its
 * label, and [defaultSuffix] is added to its spoken name. A bar too narrow for its segments (under 280dp,
 * or text at 200%) breaks into rows of three, in the same outline. [selected] null: none picked yet.
 */
@Composable
fun <T> ChoiceSegments(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    defaultOption: T? = null,
    defaultSuffix: String = ""
) {
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wrap = maxWidth < 280.dp || LocalDensity.current.fontScale >= 2f
        val rows = if (wrap) options.chunked(3) else listOf(options)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.5.dp, CarbonGray.copy(alpha = 0.16f), shape)
        ) {
            rows.forEachIndexed { rowIndex, rowOptions ->
                if (rowIndex > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(CarbonGray.copy(alpha = 0.12f)))
                Row(Modifier.fillMaxWidth()) {
                    rowOptions.forEachIndexed { index, option ->
                        if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(CarbonGray.copy(alpha = 0.12f)))
                        ChoiceSegment(
                            text = label(option),
                            isSelected = option == selected,
                            isDefault = option == defaultOption,
                            spokenSuffix = if (option == defaultOption) defaultSuffix else "",
                            onClick = { onSelected(option) },
                            modifier = Modifier.weight(1f)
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
    isDefault: Boolean,
    spokenSuffix: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .heightIn(min = 48.dp)
            .background(if (isSelected) PitchGreen else Color.White)
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = isSelected
                contentDescription = text + spokenSuffix
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFeatureSettings = "tnum"),
            color = if (isSelected) Color.White else DeepCarbon,
            textAlign = TextAlign.Center
        )
        // Always takes its space, so the segments line up whether or not one is the default.
        Box(
            Modifier
                .size(5.dp)
                .background(if (isDefault && !isSelected) PitchGreen else Color.Transparent, CircleShape)
        )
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
                onSelected = {},
                defaultOption = 30,
                defaultSuffix = ", default"
            )
            ChoiceSegments(
                options = listOf(20, 25, 30, 40, 45),
                selected = 40,
                label = { it.toString() },
                onSelected = {},
                defaultOption = 30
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
