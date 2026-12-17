package com.sportssoftw.squadcall.presentation.ui.livematch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.model.MatchLineup
import com.sportssoftw.squadcall.model.formationText
import com.sportssoftw.squadcall.model.moveToZone
import com.sportssoftw.squadcall.model.pitchSpot
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.*

// Moving a player on the pitch to a position that doesn't exist yet (design "Squadcall Pitch View", the
// "Arrastar para nova posição" artboards). While a player on the pitch is held, each outfield zone is a
// band across the pitch to drop them in: they join that zone and the formation follows (2-3-1, a defender
// to attack: 1-3-2). The rule is moveToZone (Formation.kt); this file is how it's offered.

private val BandGreen = Color(0xFF4CAF50)
private val BandPill = Color(0xFF2E7D32)
private val BandPillText = Color(0xFFA5D6A7)
private val ChangedAmber = Color(0xFFFFB300)

/** How long the "Formation now ..." notice stays, with its Undo, in milliseconds. */
internal const val FormationMoveUndoMillis = 3000

/** How far (dp) the undo toast has to be swiped sideways to be dismissed. */
internal const val FormationToastDismissDp = 80f

/**
 * The bands' extent along the pitch, as fractions from our goal line: the limits are half way between the
 * zones' lines, defence, midfield, attack. The goalkeeper's area (the first 20%) is never a band.
 */
private val ZoneBandSpans = listOf(0.20f to 0.455f, 0.455f to 0.725f, 0.725f to 0.983f)

/**
 * Where among a zone's [count] positions (after the moving player has left it) the finger is: the number
 * of positions that lie before [across], the finger's place across the band, 0 at our team's left to 1 at
 * its right. 0 is first, [count] last.
 */
internal fun zoneInsertIndex(count: Int, across: Float): Int = (0 until count).count { (it + 0.5f) / count < across }

/** The finger's place across a zone's [band] (window coordinates): 0 at our team's left to 1 at its right. */
internal fun acrossFraction(band: Rect, pointer: Offset, horizontal: Boolean, ourGoalAtStart: Boolean): Float {
    val raw = if (!horizontal) (pointer.x - band.left) / band.width else (pointer.y - band.top) / band.height
    // Lying down with our goal on the right, the pitch is turned round: our left is the bottom.
    return (if (horizontal && !ourGoalAtStart) 1f - raw else raw).coerceIn(0f, 1f)
}

/** The arrangement before and after a move to a new position, kept for its Undo. */
internal data class FormationMove(val before: MatchLineup, val after: MatchLineup)

/**
 * The three zones as bands over the pitch, shown while a player on the pitch is held. The held player's own
 * zone is only for reordering; the others add a position. A dashed line shows where among the zone's
 * players the held one would stand.
 */
@Composable
internal fun ZoneBands(
    horizontal: Boolean,
    ourGoalAtStart: Boolean,
    ownZone: Int,
    hoveredZone: Int?,
    zoneCounts: List<Int>,
    across: Float?,
    drag: PitchDragState,
    onDrop: (PitchDropKey, PitchDropKey?) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        ZoneBandSpans.forEachIndexed { index, (from, to) ->
            val zone = index + 1
            val own = zone == ownZone
            val hot = zone == hoveredZone
            // The band's place on the pitch as fractions of its width and height.
            val start = if (horizontal) (if (ourGoalAtStart) from else 1f - to) else 1f - to
            val extent = to - from
            val shape = RoundedCornerShape(6.dp)
            Box(
                Modifier
                    .offset(x = if (horizontal) maxWidth * start else 0.dp, y = if (horizontal) 0.dp else maxHeight * start)
                    .size(width = if (horizontal) maxWidth * extent else maxWidth, height = if (horizontal) maxHeight else maxHeight * extent)
                    .pitchDrag(drag, PitchDropKey.Zone(zone), null, false, onDrop)
                    .background(if (own) Color.Transparent else if (hot) BandGreen.copy(alpha = 0.26f) else PitchGreen.copy(alpha = 0.12f), shape)
                    .border(
                        if (own) 1.5.dp else if (hot) 2.dp else 1.dp,
                        if (own) Color.White.copy(alpha = 0.18f) else if (hot) BandGreen else BandGreen.copy(alpha = 0.35f),
                        shape
                    )
            ) {
                val label = stringResource(
                    if (own) Res.string.lm_zone_reorder else when (zone) {
                        1 -> Res.string.lm_zone_add_defence
                        2 -> Res.string.lm_zone_add_midfield
                        else -> Res.string.lm_zone_add_attack
                    }
                )
                Text(
                    label,
                    color = if (own) Color.White.copy(alpha = 0.62f) else if (hot) Color.White else BandPillText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = if (horizontal) 6.dp else 10.dp, top = if (horizontal) 8.dp else 6.dp)
                        .background(if (hot && !own) BandPill else DeepCarbon.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
                if (zoneCounts.getOrElse(zone - 1) { 0 } == 0) {
                    Text(
                        stringResource(Res.string.lm_zone_no_players),
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .align(if (horizontal) Alignment.BottomStart else Alignment.TopEnd)
                            .padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                    )
                }
                if (hot && across != null) {
                    // Where the player would stand among the zone's: a dashed line across the band.
                    Canvas(Modifier.fillMaxSize()) {
                        val line = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
                        if (horizontal) {
                            val y = size.height * (if (ourGoalAtStart) across else 1f - across)
                            drawLine(BandGreen, Offset(size.width * 0.12f, y), Offset(size.width * 0.88f, y), line.width, pathEffect = line.pathEffect)
                        } else {
                            val x = size.width * across
                            drawLine(BandGreen, Offset(x, size.height * 0.12f), Offset(x, size.height * 0.88f), line.width, pathEffect = line.pathEffect)
                        }
                    }
                }
            }
        }
    }
}

/** "1-3-2" with the numbers that differ from [was] in amber, for a result that's only a preview. */
private fun changedFormation(now: List<Int>, was: List<Int>, base: Color): AnnotatedString = buildAnnotatedString {
    now.forEachIndexed { index, count ->
        if (index > 0) withStyle(SpanStyle(color = base)) { append("-") }
        withStyle(SpanStyle(color = if (was.getOrNull(index) != count) ChangedAmber else base)) { append(count.toString()) }
    }
}

/** The formation chip while a held player hovers a new zone: the result, with what changed in amber, and "was 2-3-1". */
@Composable
internal fun FormationPreviewChip(now: List<Int>, was: List<Int>) {
    Row(
        Modifier
            .background(ChangedAmber.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .border(1.dp, ChangedAmber.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(changedFormation(now, was, Color.White), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(Res.string.lm_formation_was, was.formationText()), color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
    }
}

/**
 * "Formation now 1-3-2" with an Undo, and a bar that empties over [FormationMoveUndoMillis]. Swiping it sideways
 * (either way) dismisses it: [onDismiss] is called once it has moved past [FormationToastDismissDp].
 */
@Composable
internal fun FormationMoveToast(formation: String, onUndo: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val remaining = remember(formation) { Animatable(1f) }
    LaunchedEffect(formation) { remaining.animateTo(0f, tween(FormationMoveUndoMillis, easing = LinearEasing)) }
    val shift = remember(formation) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { FormationToastDismissDp.dp.toPx() }
    Column(
        modifier
            .graphicsLayer { translationX = shift.value; alpha = (1f - abs(shift.value) / (threshold * 2.5f)).coerceIn(0.2f, 1f) }
            .pointerInput(formation) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (abs(shift.value) >= threshold) onDismiss() else scope.launch { shift.animateTo(0f) } },
                    onDragCancel = { scope.launch { shift.animateTo(0f) } },
                    onHorizontalDrag = { change, delta -> change.consume(); scope.launch { shift.snapTo(shift.value + delta) } }
                )
            }
            .shadow(6.dp, RoundedCornerShape(12.dp))
            .background(Color(0xFF2C2C2E), RoundedCornerShape(12.dp))
            .semantics { contentDescription = formation }
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.lm_formation_now, formation),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Box(
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onUndo).padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) { Text(stringResource(Res.string.lm_undo), color = BandGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
        Box(Modifier.fillMaxWidth().height(3.dp)) {
            Box(Modifier.fillMaxWidth(remaining.value).fillMaxHeight().background(BandGreen))
        }
    }
}

/**
 * "Move to a new position" in a player's Change-position sheet, the tap way to what dragging does: a row per
 * outfield zone with the formation that would result (what changes in amber); the player's own zone is
 * greyed out as "current". [slot] is where they stand now; [onPick] gets the new arrangement.
 */
@Composable
internal fun MoveToZoneRows(
    formation: List<Int>,
    slots: Map<Int, String>,
    slot: Int,
    enabled: Boolean,
    onPick: (MatchLineup) -> Unit
) {
    if (slot !in 1..formation.sum() || slot !in slots) return
    val ownZone = pitchSpot(formation, slot).zone
    Text(
        stringResource(Res.string.lm_move_to_new_position).uppercase(),
        color = Color.White.copy(alpha = 0.5f),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier.padding(bottom = 4.dp)
    )
    (1..3).forEach { zone ->
        val current = zone == ownZone
        // At the end of the zone: a tap has no finger to say where, and the order is one drag away.
        val result = if (current) null else moveToZone(formation, slots, slot, zone, Int.MAX_VALUE)
        val usable = enabled && result != null
        Row(
            Modifier
                .padding(bottom = 6.dp)
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .background(Color.White.copy(alpha = if (current) 0.03f else 0.06f), RoundedCornerShape(10.dp))
                .then(if (usable) Modifier.clickable(role = Role.Button) { onPick(result!!) } else Modifier.semantics { disabled() })
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                zoneLabel(zone),
                color = Color.White.copy(alpha = if (usable) 1f else 0.4f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (current) {
                Text(stringResource(Res.string.lm_current_zone), color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp)
            } else if (result != null) {
                val now = result.formation.split("-").mapNotNull { it.toIntOrNull() }
                Text(changedFormation(now, formation, Color.White.copy(alpha = if (enabled) 1f else 0.4f)), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
