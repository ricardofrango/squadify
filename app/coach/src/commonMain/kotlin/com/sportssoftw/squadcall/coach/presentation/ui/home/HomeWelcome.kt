package com.sportssoftw.squadcall.coach.presentation.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.components.ChoiceButton
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallMark
import com.sportssoftw.squadcall.presentation.ui.components.isWide
import com.sportssoftw.squadcall.presentation.ui.components.readableWidth
import com.sportssoftw.squadcall.presentation.ui.components.shortWindow
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import org.jetbrains.compose.resources.stringResource
import squadcall.app.coach.generated.resources.Res
import squadcall.app.coach.generated.resources.coach_home_got_code
import squadcall.app.coach.generated.resources.coach_home_join
import squadcall.app.coach.generated.resources.home_create_mine
import squadcall.app.coach.generated.resources.home_create_mine_sub
import squadcall.app.coach.generated.resources.home_welcome_body
import squadcall.app.coach.generated.resources.ic_join
import squadcall.app.shared.generated.resources.ic_add
import squadcall.app.shared.generated.resources.Res as SharedRes

/**
 * Home with no age groups to list: [title] (the welcome, or "No age groups yet" for an owner whose space has none),
 * a line on how to start, and the two big choices, creating their age groups or joining with a code. Side by side
 * on a wide or short window (a phone lying down), one under the other otherwise.
 */
@Composable
internal fun HomeWelcome(title: String, onCreateAgeGroups: () -> Unit, onJoinWithCode: () -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val short = shortWindow()
        val wide = isWide
        val sideBySide = wide || short
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).readableWidth(if (sideBySide) 880.dp else 720.dp).screenContentPadding()) {
            val intro: @Composable (Modifier) -> Unit = { m ->
                Column(m.padding(top = if (short) 4.dp else 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val tile = if (short) 56.dp else 72.dp
                    Box(Modifier.size(tile).clip(RoundedCornerShape(24.dp)).background(PitchGreen), contentAlignment = Alignment.Center) {
                        SquadcallMark(size = tile * 0.62f, lightDotColor = Color.White, darkDotColor = Color.White, onTile = false)
                    }
                    Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = DeepCarbon, modifier = Modifier.padding(top = 6.dp))
                    Text(stringResource(Res.string.home_welcome_body), style = MaterialTheme.typography.bodyLarge, color = CarbonGray.copy(alpha = 0.8f), modifier = Modifier.widthIn(max = 340.dp))
                }
            }
            val choices: @Composable (Modifier) -> Unit = { m ->
                Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceButton(
                        title = stringResource(Res.string.home_create_mine),
                        subtitle = stringResource(Res.string.home_create_mine_sub),
                        icon = SharedRes.drawable.ic_add,
                        onClick = onCreateAgeGroups,
                        primary = true
                    )
                    ChoiceButton(
                        title = stringResource(Res.string.coach_home_join),
                        subtitle = stringResource(Res.string.coach_home_got_code),
                        icon = Res.drawable.ic_join,
                        onClick = onJoinWithCode
                    )
                }
            }
            if (sideBySide) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (wide && !short) 48.dp else 24.dp)) {
                    intro(Modifier.weight(1f))
                    choices(Modifier.widthIn(max = 380.dp).weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    intro(Modifier)
                    choices(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
