package com.sportssoftw.squadcall.presentation.ui.training.designer

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.sportssoftw.squadcall.model.DiagramColor
import com.sportssoftw.squadcall.model.DiagramItem
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.visibleLength

// What an exercise's items look like, seen from above (the designer's Claude Design, Pitch and Glyph).
// Each is drawn in its own units, `shapeSize`, a unit being a dp at scale 1.

private val Ink = Color(0xFF121212)
private val Equipment = Color(0xFFFBC02D)
private val SelectionGreen = Color(0xFF2E7D32)

val DiagramColor.color: Color
    get() = when (this) {
        DiagramColor.RED -> Color(0xFFD32F2F)
        DiagramColor.BLUE -> Color(0xFF1E63D6)
        DiagramColor.YELLOW -> Color(0xFFFDD835)
        DiagramColor.ORANGE -> Color(0xFFFB8C00)
        DiagramColor.WHITE -> Color.White
        DiagramColor.BLACK -> Ink
        DiagramColor.PURPLE -> Color(0xFF7B1FA2)
        DiagramColor.PINK -> Color(0xFFF06292)
    }

/** Dark text reads better on it than white. */
private val DiagramColor.isLight: Boolean
    get() = this == DiagramColor.YELLOW || this == DiagramColor.WHITE || this == DiagramColor.ORANGE || this == DiagramColor.PINK

/** An item's width and height before it's turned. */
internal val DiagramItemKind.shapeSize: Size
    get() = when (this) {
        DiagramItemKind.PLAYER, DiagramItemKind.GOALKEEPER -> Size(24f, 24f)
        DiagramItemKind.BALL -> Size(12f, 12f)
        DiagramItemKind.CONE, DiagramItemKind.DISC -> Size(14f, 14f)
        DiagramItemKind.POLE -> Size(11f, 11f)
        DiagramItemKind.MINI_GOAL -> Size(28f, 12f)
        DiagramItemKind.GOAL -> Size(48f, 12f)
        DiagramItemKind.MANNEQUIN -> Size(22f, 14f)
        DiagramItemKind.HURDLE -> Size(24f, 10f)
        DiagramItemKind.LADDER -> Size(12f, 46f)
    }

/**
 * Draws an item centred on its position, turned by its rotation, with a ring round it when [selected].
 * [scale] is its size: a player is 24dp across at 1. Its label is only written with a [labels] measurer.
 */
fun DrawScope.drawDiagramItem(
    item: DiagramItem,
    at: DiagramPosition,
    selected: Boolean,
    scale: Float = 1f,
    labels: TextMeasurer? = null
) {
    val centre = at.toOffset(size)
    val shape = item.kind.shapeSize
    val unit = scale.dp.toPx()
    withTransform({
        translate(centre.x, centre.y)
        rotate(at.rotation.toFloat(), pivot = Offset.Zero)
    }) {
        withTransform({
            scale(unit, unit, pivot = Offset.Zero)
            translate(-shape.width / 2, -shape.height / 2)
        }) { drawShape(item) }
        if (selected) drawSelection(Size(shape.width * unit, shape.height * unit), round = !item.kind.turns)
    }
    if (labels != null) drawLabel(item, centre, scale, labels)
}

private fun DrawScope.drawShape(item: DiagramItem) {
    val color = (item.color ?: DiagramColor.BLUE).color
    val middle = Offset(item.kind.shapeSize.width / 2, item.kind.shapeSize.height / 2)
    when (item.kind) {
        DiagramItemKind.PLAYER -> {
            drawCircle(color, 10.5f, middle)
            drawCircle(if (item.color == DiagramColor.WHITE) Ink else Color.White, 10.5f, middle, style = Stroke(1.6f))
        }
        DiagramItemKind.GOALKEEPER -> {
            drawCircle(color, 10.5f, middle)
            drawCircle(Ink, 10.5f, middle, style = Stroke(1.6f))
            val inner = if (item.color?.isLight == true) Ink.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.75f)
            drawCircle(inner, 8.2f, middle, style = Stroke(1f))
        }
        DiagramItemKind.BALL -> {
            drawCircle(Color.White, 5.2f, middle)
            drawCircle(Ink, 5.2f, middle, style = Stroke(0.9f))
            val patch = Path().apply {
                moveTo(6f, 3.9f); lineTo(8f, 5.35f); lineTo(7.24f, 7.7f); lineTo(4.76f, 7.7f); lineTo(4f, 5.35f); close()
            }
            drawPath(patch, Ink)
        }
        DiagramItemKind.CONE -> {
            drawCircle(color, 6.2f, middle)
            drawCircle(Color.Black.copy(alpha = 0.45f), 6.2f, middle, style = Stroke(0.8f))
            drawCircle(Color.Black.copy(alpha = 0.16f), 3.6f, middle)
            drawCircle(Color.White.copy(alpha = 0.7f), 1.6f, middle)
        }
        DiagramItemKind.DISC -> {
            // A ring from 2.6 to 6.2, the pitch showing through its hole.
            drawCircle(color, 4.4f, middle, style = Stroke(3.6f))
            drawCircle(Color.Black.copy(alpha = 0.45f), 6.2f, middle, style = Stroke(0.8f))
            drawCircle(Color.Black.copy(alpha = 0.45f), 2.6f, middle, style = Stroke(0.8f))
        }
        DiagramItemKind.POLE -> {
            // Drawn in 12 units on an 11 shape.
            val unit = 11f / 12f
            drawCircle(Color.Black.copy(alpha = 0.28f), 5.2f * unit, middle)
            drawCircle(color, 3f * unit, middle)
            drawCircle(Ink, 3f * unit, middle, style = Stroke(0.8f * unit))
        }
        DiagramItemKind.MINI_GOAL -> {
            drawRect(Color.White.copy(alpha = 0.28f), Offset(3f, 3.5f), Size(22f, 6.5f))
            drawLines(Color.White, 2f, listOf(Offset(3f, 10.5f), Offset(3f, 3f), Offset(25f, 3f), Offset(25f, 10.5f)))
        }
        DiagramItemKind.GOAL -> {
            drawRect(Color.White.copy(alpha = 0.3f), Offset(3f, 1.5f), Size(42f, 8.5f))
            drawRect(Color.White.copy(alpha = 0.5f), Offset(3f, 1.5f), Size(42f, 8.5f), style = Stroke(0.6f))
            drawLines(Color.White, 2.4f, listOf(Offset(3f, 1f), Offset(3f, 10.5f), Offset(45f, 10.5f), Offset(45f, 1f)))
        }
        DiagramItemKind.MANNEQUIN -> {
            drawOval(Color(0xFF455A64), Offset(2f, 2.4f), Size(18f, 9.2f))
            drawOval(Color.White, Offset(2f, 2.4f), Size(18f, 9.2f), style = Stroke(0.9f))
            drawCircle(Color(0xFF263238), 3.2f, middle)
        }
        DiagramItemKind.HURDLE -> {
            drawLines(Equipment, 3f, listOf(Offset(3f, 5f), Offset(21f, 5f)))
            drawLines(Ink, 1.6f, listOf(Offset(3f, 1.5f), Offset(3f, 8.5f)))
            drawLines(Ink, 1.6f, listOf(Offset(21f, 1.5f), Offset(21f, 8.5f)))
        }
        DiagramItemKind.LADDER -> {
            drawLines(Equipment, 1.4f, listOf(Offset(2f, 1f), Offset(2f, 45f)))
            drawLines(Equipment, 1.4f, listOf(Offset(10f, 1f), Offset(10f, 45f)))
            for (rung in 5..40 step 5) drawLines(Equipment, 1.4f, listOf(Offset(2f, rung.toFloat()), Offset(10f, rung.toFloat())))
        }
    }
}

/** One line through [points], round at its ends and corners. */
private fun DrawScope.drawLines(color: Color, width: Float, points: List<Offset>) {
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1..points.lastIndex) lineTo(points[i].x, points[i].y)
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A white ring just outside the item and a green one round it, the same thickness at any scale. */
private fun DrawScope.drawSelection(item: Size, round: Boolean) {
    val stroke = Stroke(2.dp.toPx())
    for ((gap, color) in listOf(7.dp.toPx() to SelectionGreen, 5.dp.toPx() to Color.White)) {
        val ring = Size(item.width + 2 * gap, item.height + 2 * gap)
        val radius = if (round) ring.minDimension / 2 else gap
        drawRoundRect(color, Offset(-ring.width / 2, -ring.height / 2), ring, CornerRadius(radius), style = stroke)
    }
}

/** A player's label, upright in the middle and sized with the item, not with the phone's text size. */
private fun DrawScope.drawLabel(item: DiagramItem, centre: Offset, scale: Float, labels: TextMeasurer) {
    val label = item.label?.trim().orEmpty()
    if (label.isEmpty() || !item.kind.takesLabel) return
    val text = labels.measure(
        text = label,
        style = TextStyle(
            color = if ((item.color ?: DiagramColor.BLUE).isLight) Ink else Color.White,
            fontSize = ((if (label.visibleLength() > 1) 9.5f else 11.5f) * scale).dp.toSp(),
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.02).em
        ),
        softWrap = false,
        maxLines = 1
    )
    drawText(text, topLeft = centre - Offset(text.size.width / 2f, text.size.height / 2f))
}
