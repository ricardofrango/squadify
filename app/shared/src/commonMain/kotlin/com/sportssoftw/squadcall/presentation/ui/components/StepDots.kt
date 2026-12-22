package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.cd_ed_step

/** A dot for each of an exercise's [steps], the [current] one (from 0) longer; tapping one goes to it. Scrolls when they don't fit. */
@Composable
fun StepDots(steps: Int, current: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(steps) { index ->
            val selected = index == current
            val description = stringResource(Res.string.cd_ed_step, index + 1)
            Box(
                Modifier.size(28.dp, 44.dp)
                    .selectable(selected, role = Role.Button) { onSelect(index) }
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(if (selected) 22.dp else 10.dp, 10.dp).background(if (selected) PitchGreen else DeepCarbon.copy(alpha = 0.25f), CircleShape))
            }
        }
    }
}

@Preview
@Composable
private fun StepDotsPreview() {
    SquadcallTheme { StepDots(steps = 4, current = 1, onSelect = {}) }
}
