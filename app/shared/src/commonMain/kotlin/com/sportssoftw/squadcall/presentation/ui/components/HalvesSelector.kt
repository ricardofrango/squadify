package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.halves_one
import squadcall.app.shared.generated.resources.halves_one_hint
import squadcall.app.shared.generated.resources.halves_two

/**
 * "2 halves · 1 half" as one segmented control, for Schedule match and Edit match. Two halves is the
 * default; one half is a single period with no half time (the live console then only offers Full time).
 */
@Composable
fun HalvesSelector(halves: Int, onSelected: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        ChoiceSegments(
            options = listOf(2, 1),
            selected = halves,
            label = { stringResource(if (it == 2) Res.string.halves_two else Res.string.halves_one) },
            onSelected = onSelected
        )
        if (halves == 1) {
            Text(
                stringResource(Res.string.halves_one_hint),
                Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = DeepCarbon.copy(alpha = 0.55f)
            )
        }
    }
}
