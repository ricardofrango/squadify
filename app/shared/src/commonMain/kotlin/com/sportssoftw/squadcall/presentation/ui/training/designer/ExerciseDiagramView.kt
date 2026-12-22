package com.sportssoftw.squadcall.presentation.ui.training.designer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.sportssoftw.squadcall.model.DIAGRAM_MAX_ITEMS
import com.sportssoftw.squadcall.model.DiagramColor
import com.sportssoftw.squadcall.model.DiagramItem
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.DiagramStep
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.ui.livematch.CourtColor
import com.sportssoftw.squadcall.presentation.ui.livematch.PitchLook
import com.sportssoftw.squadcall.presentation.ui.livematch.drawFutsalCourt
import com.sportssoftw.squadcall.presentation.ui.livematch.drawPitchLines
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

// The grass stays green whatever the club's colour.
internal val GrassColor = Color(0xFF2E7D32)
private val FootballLook = Color.White.copy(alpha = 0.85f).let { PitchLook(line = it, ours = it, theirs = it, inset = 2f / 68f) }
private val FutsalLook = PitchLook(
    line = Color.White.copy(alpha = 0.55f), ours = Color.White.copy(alpha = 0.5f), theirs = Color.White.copy(alpha = 0.3f), inset = 0.5f / 20f
)
private val FutsalHalfLook = PitchLook(
    line = Color.White.copy(alpha = 0.55f), ours = Color.White.copy(alpha = 0.4f), theirs = Color.White.copy(alpha = 0.4f), inset = 0.5f / 20f
)

/** Narrower than this it's a list's thumbnail: items relatively bigger, no labels. */
private val ThumbnailWidth = 100.dp

/** How close to an item's middle a touch still counts as on it, however small the item. */
private val TouchRadius = 24.dp

/**
 * An exercise's drawing at one [step] (from 0), or [playing] all of them in a loop. It takes the pitch's
 * proportions ([pitchAspect]) inside the space it's given. [showPaths] adds a dashed line from where each
 * item was the step before.
 *
 * With no callbacks it only draws, and scrolling over it works as usual; while [playing] touches do
 * nothing. [onItemDrag] is called once, when the item is let go, with where it was left (inside the
 * pitch); until then the view moves it by itself.
 */
@Composable
fun ExerciseDiagramView(
    diagram: ExerciseDiagram,
    sport: SportType,
    modifier: Modifier = Modifier,
    step: Int = 0,
    playing: Boolean = false,
    showPaths: Boolean = false,
    selectedId: String? = null,
    onItemDrag: ((id: String, to: DiagramPosition) -> Unit)? = null,
    onItemTap: ((id: String) -> Unit)? = null,
    onEmptyTap: (() -> Unit)? = null,
    // A dashed movement tapped (its item's id): takes it back.
    onMovementTap: ((id: String) -> Unit)? = null
) {
    val shownStep = step.coerceIn(diagram.steps.indices)
    val plays = playing && diagram.steps.size > 1
    val seconds = if (plays) playbackSeconds(diagram.steps.size) else null

    // The item under the finger. Kept once let go, so it doesn't jump back until the new drawing arrives.
    var held by remember { mutableStateOf<Pair<String, DiagramPosition>?>(null) }
    LaunchedEffect(diagram, shownStep, playing) { held = null }

    val latestDiagram by rememberUpdatedState(diagram)
    val latestStep by rememberUpdatedState(shownStep)
    val latestDrag by rememberUpdatedState(onItemDrag)
    val latestTap by rememberUpdatedState(onItemTap)
    val latestEmptyTap by rememberUpdatedState(onEmptyTap)
    val latestMovementTap by rememberUpdatedState(onMovementTap)
    val touchable = !playing && (onItemDrag != null || onItemTap != null || onEmptyTap != null || onMovementTap != null)
    val gestures = if (!touchable) Modifier else Modifier.pointerInput(sport) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val pitch = size.toSize()
            val unit = itemScale(pitch.width.toDp(), sport).dp.toPx()
            val id = latestDiagram.itemAt(down.position, latestStep, pitch, unit, TouchRadius.toPx())
            if (id == null || latestDrag == null) {
                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                up.consume()
                val movement = if (id == null) latestDiagram.movementAt(latestStep, down.position, pitch, TouchRadius.toPx()) else null
                when {
                    id != null -> latestTap?.invoke(id)
                    movement != null && latestMovementTap != null -> latestMovementTap?.invoke(movement)
                    else -> latestEmptyTap?.invoke()
                }
                return@awaitEachGesture
            }
            val moved = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            if (moved == null) {
                // Lifted without moving is a tap; taken by something else is nothing.
                val up = currentEvent.changes.firstOrNull { it.id == down.id && it.changedToUp() } ?: return@awaitEachGesture
                up.consume()
                latestTap?.invoke(id)
                return@awaitEachGesture
            }
            val start = latestDiagram.steps[latestStep].positions[id] ?: return@awaitEachGesture
            // Moves with the finger from where it was, wherever on the item the finger landed.
            val grip = start.toOffset(pitch) - down.position
            fun under(finger: Offset) = (finger + grip).toPosition(pitch).copy(rotation = start.rotation)
            held = id to under(moved.position)
            val letGo = drag(moved.id) { change ->
                change.consume()
                // Gone when the drawing or the step changed meanwhile: the rest of the drag does nothing.
                if (held != null) held = id to under(change.position)
            }
            if (letGo) held?.let { (_, to) -> latestDrag?.invoke(id, to) } else held = null
        }
    }

    BoxWithConstraints(modifier.aspectRatio(pitchAspect(sport, diagram.pitch))) {
        val thumbnail = maxWidth < ThumbnailWidth
        val scale = itemScale(maxWidth, sport)
        val labels = rememberTextMeasurer(cacheSize = DIAGRAM_MAX_ITEMS)
        val futsal = sport == SportType.FUTSAL
        Canvas(
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(if (thumbnail) 4.dp else 10.dp))
                .background(if (futsal) CourtColor else GrassColor)
        ) { drawExercisePitch(futsal, diagram.pitch) }
        // Not clipped: a goal on the line and the selected item's ring go a little over the edge.
        Canvas(Modifier.fillMaxSize().then(gestures)) {
            val shown = held?.let { (id, at) -> diagram.withItemAt(id, shownStep, at) } ?: diagram
            if (showPaths && seconds == null) drawPaths(shown, shownStep, scale)
            val positions = seconds?.let { shown.positionsAt(it.value) } ?: shown.steps[shownStep].positions
            for (item in shown.items) {
                val at = positions[item.id] ?: continue
                drawDiagramItem(item, at, selected = item.id == selectedId, scale = scale, labels = labels.takeUnless { thumbnail })
            }
        }
    }
}

/** The seconds into the animation, a second a step, over and over. Read it only while drawing. */
@Composable
private fun playbackSeconds(steps: Int): State<Float> =
    rememberInfiniteTransition().animateFloat(
        initialValue = 0f,
        targetValue = steps.toFloat(),
        animationSpec = infiniteRepeatable(tween(steps * 1000, easing = LinearEasing), RepeatMode.Restart)
    )

/** The width of the area shown over its height, from its real measures. */
internal fun pitchAspect(sport: SportType, pitch: DiagramPitch): Float {
    val (width, length) = when (sport) {
        SportType.FOOTBALL -> 68f to 105f
        SportType.FUTSAL -> 20f to 40f
    }
    return width / if (pitch == DiagramPitch.HALF) length / 2 else length
}

internal fun DiagramPosition.toOffset(size: Size): Offset = Offset(x * size.width, y * size.height)

/** The place on the pitch, or the closest one on its edge for a point outside. */
internal fun Offset.toPosition(size: Size): DiagramPosition = DiagramPosition(x / size.width, y / size.height).clamped()

/**
 * The item touched at [point], or null: the closest one, the one on top when several are as close.
 * [unit] is a shape's unit in pixels, and an item is at least [touch] pixels to each side of its middle.
 */
internal fun ExerciseDiagram.itemAt(point: Offset, step: Int, size: Size, unit: Float, touch: Float): String? {
    var closest: String? = null
    var least = Float.MAX_VALUE
    for (item in items) {
        val at = steps[step].positions[item.id] ?: continue
        val away = point - at.toOffset(size)
        // Turned back, so the item's sides are straight again.
        val angle = -at.rotation * PI.toFloat() / 180f
        val x = abs(away.x * cos(angle) - away.y * sin(angle))
        val y = abs(away.x * sin(angle) + away.y * cos(angle))
        val halfWidth = item.kind.shapeSize.width * unit / 2
        val halfHeight = item.kind.shapeSize.height * unit / 2
        if (x > max(halfWidth, touch) || y > max(halfHeight, touch)) continue
        val distance = hypot(max(0f, x - halfWidth), max(0f, y - halfHeight))
        if (distance <= least) {
            least = distance
            closest = item.id
        }
    }
    return closest
}

/** How big items are on a pitch this wide: about the same on every board, smaller with a thumbnail. */
private fun itemScale(width: Dp, sport: SportType): Float =
    if (width < ThumbnailWidth) width.value / 270f * (if (sport == SportType.FUTSAL) 1.4f else 1.15f)
    else width.value.coerceIn(250f, 340f) / 270f

private fun ExerciseDiagram.withItemAt(id: String, step: Int, at: DiagramPosition): ExerciseDiagram =
    copy(steps = steps.mapIndexed { i, it -> if (i == step) DiagramStep(it.positions + (id to at)) else it })

private fun DrawScope.drawExercisePitch(futsal: Boolean, pitch: DiagramPitch) {
    // NONE: the grass or the court with no lines on it.
    val lines = pitch != DiagramPitch.NONE
    val half = pitch == DiagramPitch.HALF
    if (futsal) {
        if (lines) drawFutsalCourt(horizontal = false, ourGoalAtStart = true, half = half, look = if (half) FutsalHalfLook else FutsalLook)
        return
    }
    // Mown stripes, each as deep on a half as on the whole pitch.
    val stripes = if (half) 6 else 12
    val depth = size.height / stripes
    for (i in 0 until stripes step 2) {
        drawRect(Color.White.copy(alpha = 0.06f), topLeft = Offset(0f, i * depth), size = Size(size.width, depth))
    }
    if (lines) drawPitchLines(horizontal = false, ourGoalAtStart = true, half = half, look = FootballLook)
}

/** The item whose movement into [step] passes within [slop] of [at], the nearest one. */
private fun ExerciseDiagram.movementAt(step: Int, at: Offset, pitch: Size, slop: Float): String? {
    val nearest = movementsInto(step).minByOrNull { distanceToSegment(at, it.from.toOffset(pitch), it.to.toOffset(pitch)) } ?: return null
    return nearest.id.takeIf { distanceToSegment(at, nearest.from.toOffset(pitch), nearest.to.toOffset(pitch)) <= slop }
}

private fun distanceToSegment(point: Offset, a: Offset, b: Offset): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lengthSquared = dx * dx + dy * dy
    val t = if (lengthSquared == 0f) 0f else (((point.x - a.x) * dx + (point.y - a.y) * dy) / lengthSquared).coerceIn(0f, 1f)
    return hypot(point.x - (a.x + t * dx), point.y - (a.y + t * dy))
}

/** For each item that moved to get here, a dashed line and a dashed ring where it was. */
private fun DrawScope.drawPaths(diagram: ExerciseDiagram, step: Int, scale: Float) {
    val before = diagram.steps.getOrNull(step - 1)?.positions ?: return
    val balls = diagram.items.filter { it.kind == DiagramItemKind.BALL }.mapNotNull { before[it.id] }
    val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
    for ((from, to) in diagram.pathsInto(step)) {
        val start = from.toOffset(size)
        drawLine(Color.White.copy(alpha = 0.9f), start, to.toOffset(size), 1.6.dp.toPx(), StrokeCap.Round, dash)
        val across = (if (from in balls) 10f else 20f) * scale
        drawCircle(
            Color.White.copy(alpha = 0.85f), radius = across.dp.toPx() / 2, center = start,
            style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
        )
    }
}

// ---- Previews ----

private fun previewDiagram(pitch: DiagramPitch): ExerciseDiagram {
    fun at(x: Float, y: Float, rotation: Int = 0) = DiagramPosition(x, y, rotation)
    val placed = listOf(
        DiagramItem("goal", DiagramItemKind.GOAL) to at(0.5f, 0.015f),
        DiagramItem("mini", DiagramItemKind.MINI_GOAL) to at(0.2f, 0.15f),
        DiagramItem("dummy", DiagramItemKind.MANNEQUIN) to at(0.66f, 0.3f),
        DiagramItem("hurdle", DiagramItemKind.HURDLE) to at(0.12f, 0.4f, 45),
        DiagramItem("ladder", DiagramItemKind.LADDER) to at(0.9f, 0.4f),
        DiagramItem("cone", DiagramItemKind.CONE, DiagramColor.ORANGE) to at(0.3f, 0.55f),
        DiagramItem("disc", DiagramItemKind.DISC, DiagramColor.YELLOW) to at(0.7f, 0.55f),
        DiagramItem("pole", DiagramItemKind.POLE, DiagramColor.RED) to at(0.1f, 0.6f),
        DiagramItem("gk", DiagramItemKind.GOALKEEPER, DiagramColor.YELLOW, "GR") to at(0.5f, 0.1f),
        DiagramItem("p7", DiagramItemKind.PLAYER, DiagramColor.BLUE, "7") to at(0.3f, 0.8f),
        DiagramItem("p10", DiagramItemKind.PLAYER, DiagramColor.WHITE, "10") to at(0.6f, 0.75f),
        DiagramItem("ball", DiagramItemKind.BALL) to at(0.36f, 0.83f)
    )
    val first = placed.associate { (item, position) -> item.id to position }
    val second = first + mapOf("p7" to at(0.2f, 0.65f), "ball" to at(0.55f, 0.7f))
    return ExerciseDiagram(pitch = pitch, items = placed.map { it.first }, steps = listOf(DiagramStep(first), DiagramStep(second)))
}

@Preview(widthDp = 260)
@Composable
private fun ExerciseDiagramFootballPreview() {
    ExerciseDiagramView(previewDiagram(DiagramPitch.FULL), SportType.FOOTBALL, step = 1, showPaths = true, selectedId = "p7")
}

@Preview(widthDp = 328)
@Composable
private fun ExerciseDiagramFootballHalfPreview() {
    ExerciseDiagramView(previewDiagram(DiagramPitch.HALF), SportType.FOOTBALL, selectedId = "hurdle")
}

@Preview(widthDp = 200)
@Composable
private fun ExerciseDiagramFutsalPreview() {
    ExerciseDiagramView(previewDiagram(DiagramPitch.FULL), SportType.FUTSAL)
}

@Preview(widthDp = 300)
@Composable
private fun ExerciseDiagramFutsalHalfPreview() {
    ExerciseDiagramView(previewDiagram(DiagramPitch.HALF), SportType.FUTSAL)
}

@Preview(widthDp = 40)
@Composable
private fun ExerciseDiagramThumbnailPreview() {
    ExerciseDiagramView(previewDiagram(DiagramPitch.FULL), SportType.FOOTBALL)
}
