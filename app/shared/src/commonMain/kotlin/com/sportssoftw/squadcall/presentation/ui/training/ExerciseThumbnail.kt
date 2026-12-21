package com.sportssoftw.squadcall.presentation.ui.training

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.ui.livematch.CourtColor
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.training.designer.DesignerBoard
import com.sportssoftw.squadcall.presentation.ui.training.designer.ExerciseDiagramView
import com.sportssoftw.squadcall.presentation.ui.training.designer.GrassColor

/** A list row's small picture of an exercise's first step, on a tile of the pitch's colour so every row's is the same size. */
@Composable
internal fun ExerciseThumbnail(diagram: ExerciseDiagram, sport: SportType, modifier: Modifier = Modifier) {
    Box(
        modifier.size(44.dp, 64.dp).clip(RoundedCornerShape(8.dp)).background(if (sport == SportType.FUTSAL) CourtColor else GrassColor),
        contentAlignment = Alignment.Center
    ) {
        ExerciseDiagramView(diagram, sport, Modifier.widthIn(max = if (diagram.pitch == DiagramPitch.HALF) 44.dp else 40.dp))
    }
}

/** A small two-step drawing for the previews. */
internal fun previewDrawing(pitch: DiagramPitch = DiagramPitch.FULL): ExerciseDiagram =
    DesignerBoard.empty(pitch)
        .add(DiagramItemKind.GOAL, DiagramPosition(0.5f, 0.015f), id = "goal")
        .add(DiagramItemKind.GOALKEEPER, DiagramPosition(0.5f, 0.1f), id = "gk")
        .add(DiagramItemKind.CONE, DiagramPosition(0.3f, 0.5f), id = "cone")
        .add(DiagramItemKind.PLAYER, DiagramPosition(0.3f, 0.8f), id = "p7")
        .addStep()
        .move("p7", DiagramPosition(0.6f, 0.6f))
        .toDiagramOrNull()!!

@Preview
@Composable
private fun ExerciseThumbnailPreview() {
    SquadcallTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SportType.entries.forEach { sport -> DiagramPitch.entries.forEach { ExerciseThumbnail(previewDrawing(it), sport) } }
        }
    }
}
