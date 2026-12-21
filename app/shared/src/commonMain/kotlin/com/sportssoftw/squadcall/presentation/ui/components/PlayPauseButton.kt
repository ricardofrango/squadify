package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.cd_pause
import squadcall.app.shared.generated.resources.cd_play
import squadcall.app.shared.generated.resources.ic_pause
import squadcall.app.shared.generated.resources.ic_play

/** Plays an exercise's animation, or pauses it while [playing]: a round 44dp button in the club's colour. */
@Composable
fun PlayPauseButton(playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (enabled) PitchGreen else PitchGreen.copy(alpha = 0.45f),
        modifier = modifier.size(44.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(if (playing) Res.drawable.ic_pause else Res.drawable.ic_play),
                stringResource(if (playing) Res.string.cd_pause else Res.string.cd_play),
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Preview
@Composable
private fun PlayPauseButtonPreview() {
    SquadcallTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayPauseButton(playing = false, onClick = {})
            PlayPauseButton(playing = true, onClick = {})
            PlayPauseButton(playing = false, onClick = {}, enabled = false)
        }
    }
}
