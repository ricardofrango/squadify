package com.sportssoftw.squadcall.presentation.ui.training

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.ExerciseTag
import com.sportssoftw.squadcall.model.ExerciseTagGroup
import com.sportssoftw.squadcall.presentation.ui.components.DialogPrimaryButton
import com.sportssoftw.squadcall.presentation.ui.components.DialogSecondaryButton
import com.sportssoftw.squadcall.presentation.ui.components.FilterSheetFrame
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallFilterChip
import com.sportssoftw.squadcall.presentation.ui.components.StatsHeading
import com.sportssoftw.squadcall.presentation.ui.components.StatsSecondaryText
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.training.designer.label
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.filter_clear
import squadcall.app.shared.generated.resources.lib_filters
import squadcall.app.shared.generated.resources.lib_filters_help
import squadcall.app.shared.generated.resources.lib_see_n

/**
 * The library's filters: the tags its exercises use, by group ([tagsInUse]), each with how many have it ([counts]).
 * Each choice applies straight away; [results] is how many exercises are left.
 */
@Composable
internal fun ExerciseFilterSheet(
    groups: Map<ExerciseTagGroup, List<ExerciseTag>>,
    counts: Map<ExerciseTag, Int>,
    filters: Set<ExerciseTag>,
    results: Int,
    onToggle: (ExerciseTag) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    FilterSheetFrame(onDismiss, stringResource(Res.string.lib_filters)) {
        FiltersHelp()
        // Shrinks and scrolls, so the buttons stay on screen on a phone lying down.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { FilterGroups(groups, counts, filters, onToggle) }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DialogSecondaryButton(stringResource(Res.string.filter_clear), Modifier.weight(1f), onClick = onClear)
            DialogPrimaryButton(pluralStringResource(Res.plurals.lib_see_n, results, results), Modifier.weight(2f), onClick = onDismiss)
        }
    }
}

/** The same filters beside the list, on a window with room for both. */
@Composable
internal fun ExerciseFilterPanel(
    groups: Map<ExerciseTagGroup, List<ExerciseTag>>,
    counts: Map<ExerciseTag, Int>,
    filters: Set<ExerciseTag>,
    onToggle: (ExerciseTag) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(modifier.fillMaxHeight(), color = Color.White) {
        Column {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp)) {
                Text(
                    stringResource(Res.string.lib_filters), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = DeepCarbon,
                    modifier = Modifier.semantics { heading() }
                )
                FiltersHelp()
                FilterGroups(groups, counts, filters, onToggle)
            }
            HorizontalDivider(color = CarbonGray.copy(alpha = 0.1f))
            DialogSecondaryButton(stringResource(Res.string.filter_clear), Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), onClick = onClear)
        }
    }
}

@Composable
private fun FiltersHelp() {
    Text(
        stringResource(Res.string.lib_filters_help), style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText,
        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
    )
}

@Composable
private fun FilterGroups(
    groups: Map<ExerciseTagGroup, List<ExerciseTag>>,
    counts: Map<ExerciseTag, Int>,
    filters: Set<ExerciseTag>,
    onToggle: (ExerciseTag) -> Unit
) {
    groups.entries.forEachIndexed { index, (group, tags) ->
        if (index > 0) Spacer(Modifier.height(14.dp))
        StatsHeading(group.label(), Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tags.forEach { tag -> SquadcallFilterChip("${tag.label()} · ${counts[tag] ?: 0}", tag in filters) { onToggle(tag) } }
        }
    }
}

// ---- Previews ----

@Preview(widthDp = 340, heightDp = 600)
@Composable
private fun ExerciseFilterPanelPreview() {
    val groups = mapOf(
        ExerciseTagGroup.PHASE to listOf(ExerciseTag.BUILD_UP, ExerciseTag.FINISHING),
        ExerciseTagGroup.TECHNICAL to listOf(ExerciseTag.PASSING, ExerciseTag.RECEIVING, ExerciseTag.SHOOTING)
    )
    SquadcallTheme { ExerciseFilterPanel(groups, groups.values.flatten().associateWith { 3 }, setOf(ExerciseTag.PASSING), {}, {}) }
}
