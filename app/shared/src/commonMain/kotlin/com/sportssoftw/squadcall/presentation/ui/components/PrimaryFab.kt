package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.ic_add

/** The app's floating action for a list's main "add": `PitchGreen` with a white [icon] and [text]. */
@Composable
fun PrimaryFab(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: DrawableResource = Res.drawable.ic_add) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = PitchGreen,
        contentColor = Color.White,
        icon = { Icon(painterResource(icon), contentDescription = null) },
        text = { Text(text, fontWeight = FontWeight.Bold) }
    )
}

/**
 * The same floating action with only its [icon] (56dp, the coach Home's "+" that opens a menu of adds); [contentDescription]
 * names it for screen readers.
 */
@Composable
fun PrimaryIconFab(contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: DrawableResource = Res.drawable.ic_add) {
    FloatingActionButton(onClick = onClick, modifier = modifier, containerColor = PitchGreen, contentColor = Color.White) {
        Icon(painterResource(icon), contentDescription = contentDescription)
    }
}

@Preview
@Composable
private fun PrimaryFabPreview() {
    SquadcallTheme { PrimaryFab(text = "Add age groups", onClick = {}) }
}

@Preview
@Composable
private fun PrimaryIconFabPreview() {
    SquadcallTheme { PrimaryIconFab(contentDescription = "Add", onClick = {}) }
}
