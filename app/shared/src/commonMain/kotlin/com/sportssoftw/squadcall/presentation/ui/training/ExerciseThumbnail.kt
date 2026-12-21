package com.sportssoftw.squadcall.presentation.ui.training

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.ui.livematch.CourtColor
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.training.designer.DesignerBoard
import com.sportssoftw.squadcall.presentation.ui.training.designer.ExerciseDiagramView
import com.sportssoftw.squadcall.presentation.ui.training.designer.GrassColor
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.ed_no_drawing

private val NoDrawingFill = Color(0xFFFAFAFA)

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

/** The tile of an exercise without a drawing, the size of an [ExerciseThumbnail]: dashed, with an empty pitch. */
@Composable
internal fun NoDrawingTile(modifier: Modifier = Modifier) {
    val description = stringResource(Res.string.ed_no_drawing)
    Canvas(modifier.size(44.dp, 64.dp).semantics { contentDescription = description; role = Role.Image }) {
        val edge = 1.5.dp.toPx()
        val corner = CornerRadius(8.dp.toPx())
        drawRoundRect(NoDrawingFill, cornerRadius = corner)
        drawRoundRect(
            CarbonGray.copy(alpha = 0.25f), topLeft = Offset(edge / 2, edge / 2), size = Size(size.width - edge, size.height - edge), cornerRadius = corner,
            style = Stroke(edge, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
        )
        val line = DeepCarbon.copy(alpha = 0.35f)
        val stroke = 1.3.dp.toPx()
        val pitch = Size(18.dp.toPx(), 26.dp.toPx())
        val left = center.x - pitch.width / 2
        drawRoundRect(line, topLeft = Offset(left, center.y - pitch.height / 2), size = pitch, cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(stroke))
        drawLine(line, Offset(left, center.y), Offset(left + pitch.width, center.y), stroke)
        drawCircle(line, radius = 3.2.dp.toPx(), style = Stroke(stroke))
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
            NoDrawingTile()
        }
    }
}
