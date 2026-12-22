package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.LocalClubPalette
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.DeepGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.cd_remove_filter
import squadcall.app.shared.generated.resources.ef_filters_on
import squadcall.app.shared.generated.resources.ic_close
import squadcall.app.shared.generated.resources.ic_filter
import squadcall.app.shared.generated.resources.lib_filters


/** Opens a list's filters, beside its search field and as tall as it; green, with how many are on, while [count] isn't zero. */
@Composable
fun FiltersButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val active = count > 0
    val content = if (active) LocalClubPalette.current.accent else DeepCarbon
    val description = if (active) stringResource(Res.string.ef_filters_on, count) else stringResource(Res.string.lib_filters)
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { role = Role.Button; contentDescription = description },
        shape = RoundedCornerShape(18.dp),
        color = if (active) LocalClubPalette.current.accent.copy(alpha = 0.12f) else Color.White,
        border = BorderStroke(1.dp, if (active) LocalClubPalette.current.accent else CarbonGray.copy(alpha = 0.3f))
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp).clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(painterResource(Res.drawable.ic_filter), null, tint = content, modifier = Modifier.size(18.dp))
            Text(stringResource(Res.string.lib_filters), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = content, maxLines = 1)
            if (active) {
                Box(Modifier.sizeIn(minWidth = 20.dp, minHeight = 20.dp).background(LocalClubPalette.current.accent, CircleShape).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                    Text(count.toString(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                }
            }
        }
    }
}

/** A filter that's on, by name with a cross: tapping it takes it off. 36dp tall, without Material's invisible space around it. */
@Composable
fun ActiveFilterChip(label: String, onRemove: () -> Unit) = CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
    val description = stringResource(Res.string.cd_remove_filter, label)
    Surface(
        onClick = onRemove,
        modifier = Modifier.semantics { role = Role.Button; contentDescription = description },
        shape = CircleShape,
        color = LocalClubPalette.current.accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, LocalClubPalette.current.accent)
    ) {
        Row(
            Modifier.heightIn(min = 36.dp).padding(start = 12.dp, end = 8.dp).clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = LocalClubPalette.current.accent,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
            )
            Icon(painterResource(Res.drawable.ic_close), null, tint = LocalClubPalette.current.accent, modifier = Modifier.size(16.dp))
        }
    }
}

@Preview
@Composable
private fun FilterControlsPreview() {
    SquadcallTheme {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FiltersButton(0, {})
            FiltersButton(2, {})
            ActiveFilterChip("Build-up", {})
        }
    }
}
