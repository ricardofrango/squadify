package com.sportssoftw.squadcall.presentation.ui.training.designer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.sportssoftw.squadcall.model.DIAGRAM_LABEL_MAX
import com.sportssoftw.squadcall.model.DIAGRAM_MAX_ITEMS
import com.sportssoftw.squadcall.model.DIAGRAM_MAX_STEPS
import com.sportssoftw.squadcall.model.DiagramColor
import com.sportssoftw.squadcall.model.DiagramItem
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.visibleLength
import com.sportssoftw.squadcall.presentation.ui.components.DestructiveButton
import com.sportssoftw.squadcall.presentation.ui.components.FormTextField
import com.sportssoftw.squadcall.presentation.ui.components.PlayPauseButton
import com.sportssoftw.squadcall.presentation.ui.components.SecondaryButton
import com.sportssoftw.squadcall.presentation.ui.components.SegmentedFilter
import com.sportssoftw.squadcall.presentation.ui.components.StatsHeading
import com.sportssoftw.squadcall.presentation.ui.components.StatsSecondaryText
import com.sportssoftw.squadcall.presentation.ui.theme.LocalClubPalette
import com.sportssoftw.squadcall.presentation.ui.theme.AlertRed
import com.sportssoftw.squadcall.presentation.ui.theme.AmberText
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How far one tap on Rotate turns an item. */
private const val ROTATE_STEP = 45

/** How long "you reached the maximum" stays over the pitch, which it covers a part of. */
private const val LIMIT_NOTE_MILLIS = 5_000L

private val TrayGrass = Color(0xFF2E7D32)

/**
 * The first step: the pitch with its size switch, the tray of items (dragged onto the pitch, or tapped to
 * put one near its middle), and the steps. The item selected gets its tools in a bar over the pitch.
 * [panes]: the tray on the left and the selected item's tools on the right instead (a wide window), with
 * [action] (Continue) at the foot of the right one when there's no room for a bar under them.
 */
@Composable
internal fun DesignerBoardPage(
    state: ExerciseDesignerUiState,
    panes: Boolean,
    onBoard: ((DesignerBoard) -> DesignerBoard) -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    val board = state.board
    val full = board.diagram.items.size >= DIAGRAM_MAX_ITEMS
    val trayDrag = remember { TrayDrag() }
    val tray = TrayActions(
        enabled = !full,
        drag = trayDrag,
        onAdd = { kind -> onBoard { it.add(kind, it.freeSpot()).select(null) } },
        onDrop = { kind, at -> onBoard { it.add(kind, at).select(null) } }
    )
    Box(modifier.onGloballyPositioned { trayDrag.page = it }) {
        if (panes) {
            val short = action != null
            Row(Modifier.fillMaxSize()) {
                TrayPane(tray, Modifier.width(if (short) 176.dp else 240.dp).fillMaxHeight(), columns = if (short) 2 else 3)
                VerticalDivider(color = CarbonGray.copy(alpha = 0.12f))
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!short) PitchSizeRow(board, onBoard)
                    BoardPitch(state, full, trayDrag, floatingTools = false, onBoard, Modifier.weight(1f).fillMaxWidth())
                    if (!short) StepsRow(state, onBoard, onTogglePlay, Modifier.widthIn(max = 560.dp))
                }
                VerticalDivider(color = CarbonGray.copy(alpha = 0.12f))
                Column(
                    Modifier.width(280.dp).fillMaxHeight().background(Color.White).verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (short) {
                        PitchSizeRow(board, onBoard, stacked = true)
                        StepsRow(state, onBoard, onTogglePlay, showTitle = false)
                    }
                    SelectedItemPane(state, onBoard, Modifier.padding(horizontal = 16.dp))
                    action?.let { Box(Modifier.padding(horizontal = 16.dp)) { it() } }
                }
            }
        } else {
            // The keyboard (an item's label) takes about half the screen: what's left goes to the pitch.
            val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            Column(Modifier.fillMaxSize()) {
                if (!typing) PitchSizeRow(board, onBoard)
                BoardPitch(state, full, trayDrag, floatingTools = true, onBoard, Modifier.weight(1f).fillMaxWidth())
                if (!typing) {
                    Column(Modifier.fillMaxWidth().background(Color.White)) {
                        HorizontalDivider(color = CarbonGray.copy(alpha = 0.12f))
                        TrayStrip(tray)
                        HorizontalDivider(color = CarbonGray.copy(alpha = 0.08f))
                        StepsRow(state, onBoard, onTogglePlay)
                    }
                }
            }
        }
        trayDrag.kind?.let { kind ->
            ItemGlyph(kind, 44.dp, Modifier.offset { IntOffset((trayDrag.at.x - 22.dp.toPx()).roundToInt(), (trayDrag.at.y - 22.dp.toPx()).roundToInt()) })
        }
    }
}

// ---- The pitch ----

/** The pitch: full, half, or none (a plain green or court). */
@Composable
private fun PitchSizeRow(board: DesignerBoard, onBoard: ((DesignerBoard) -> DesignerBoard) -> Unit, stacked: Boolean = false) {
    val size: @Composable (Modifier) -> Unit = { sizeModifier ->
        SegmentedFilter(
            options = DiagramPitch.entries,
            selected = board.diagram.pitch,
            label = {
                stringResource(
                    when (it) {
                        DiagramPitch.FULL -> Res.string.ed_pitch_full
                        DiagramPitch.HALF -> Res.string.ed_pitch_half
                        DiagramPitch.NONE -> Res.string.ed_pitch_none
                    }
                )
            },
            onSelect = { pitch -> onBoard { it.setPitch(pitch) } },
            modifier = sizeModifier
        )
    }
    if (stacked) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { size(Modifier) }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding.Horizontal, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { size(Modifier.widthIn(max = 360.dp)) }
        }
    }
}

@Composable
private fun BoardPitch(
    state: ExerciseDesignerUiState,
    full: Boolean,
    trayDrag: TrayDrag,
    floatingTools: Boolean,
    onBoard: ((DesignerBoard) -> DesignerBoard) -> Unit,
    modifier: Modifier
) {
    val board = state.board
    val diagram = board.diagram
    val clearSelection by rememberUpdatedState<() -> Unit> { onBoard { it.select(null) } }
    // A tap on the grey around the pitch deselects. Taps the pitch, its tools or a button take are theirs.
    val deselectOnTap = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
            if (!down.isConsumed && !up.isConsumed) clearSelection()
        }
    }
    BoxWithConstraints(modifier.then(deselectOnTap), contentAlignment = Alignment.Center) {
        val aspect = pitchAspect(state.sport, diagram.pitch)
        // Room round it for a goal on the line and a selected item's ring.
        val width = minOf(maxWidth - 32.dp, (maxHeight - 16.dp) * aspect).coerceAtLeast(1.dp)
        val height = width / aspect
        val description = boardDescription(state.sport, diagram, board.step)
        ExerciseDiagramView(
            diagram = diagram,
            sport = state.sport,
            modifier = Modifier.size(width, height).onGloballyPositioned { trayDrag.pitch = it }.semantics { contentDescription = description },
            step = board.step,
            playing = state.playing,
            showPaths = true,
            selectedId = board.selectedId.takeUnless { state.playing },
            onItemDrag = { id, to -> onBoard { it.move(id, to) } },
            onItemTap = { id -> onBoard { it.select(id.takeIf { tapped -> tapped != it.selectedId }) } },
            onEmptyTap = { onBoard { it.select(null) } },
            onMovementTap = { id -> onBoard { it.removeMovement(id) } }
        )
        if (board.isEmpty) EmptyBoardNote()

        var limitNote by remember { mutableStateOf(false) }
        LaunchedEffect(full) {
            limitNote = full
            if (full) {
                delay(LIMIT_NOTE_MILLIS)
                limitNote = false
            }
        }
        if (limitNote) LimitNote(Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 8.dp))

        val item = diagram.items.firstOrNull { it.id == board.selectedId }
        val at = item?.let { diagram.steps[board.step].positions[it.id] }
        if (floatingTools && !state.playing && item != null && at != null) {
            val density = LocalDensity.current
            val anchor = with(density) {
                Offset(((maxWidth - width) / 2 + width * at.x).toPx(), ((maxHeight - height) / 2 + height * at.y).toPx())
            }
            FloatingTools(anchor) {
                key(item.id) { ItemToolbar(item, onBoard) }
            }
        }
    }
}

/** "Football pitch, half pitch, step 1 of 3": what a screen reader says for the drawing. */
@Composable
internal fun boardDescription(sport: SportType, diagram: ExerciseDiagram, step: Int): String = stringResource(
    Res.string.cd_ed_board,
    stringResource(
        when (sport) {
            SportType.FOOTBALL -> Res.string.cd_ed_football_pitch
            SportType.FUTSAL -> Res.string.cd_ed_futsal_court
        }
    ),
    stringResource(
        when (diagram.pitch) {
            DiagramPitch.FULL -> Res.string.cd_ed_full
            DiagramPitch.HALF -> Res.string.cd_ed_half
            DiagramPitch.NONE -> Res.string.cd_ed_none
        }
    ),
    step + 1,
    diagram.steps.size
)

/** What to do with an empty board. Touches go through it. */
@Composable
private fun EmptyBoardNote() {
    Column(
        Modifier.padding(8.dp).widthIn(max = 228.dp).background(DeepCarbon.copy(alpha = 0.78f), RoundedCornerShape(16.dp)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(Res.string.ed_empty_title), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color.White, textAlign = TextAlign.Center)
        Text(stringResource(Res.string.ed_empty_body), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.82f), textAlign = TextAlign.Center)
        Text(stringResource(Res.string.ed_empty_optional), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
    }
}

@Composable
private fun LimitNote(modifier: Modifier) {
    Surface(modifier.semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(10.dp), color = Color(0xFF323232), shadowElevation = 4.dp) {
        Text(
            stringResource(Res.string.ed_items_limit, DIAGRAM_MAX_ITEMS),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        )
    }
}

// ---- The selected item ----

/** Puts [content] over the item at [anchor], or under it when there's no room above, inside the space given. */
@Composable
private fun FloatingTools(anchor: Offset, content: @Composable () -> Unit) {
    Box(
        Modifier.layout { measurable, constraints ->
            val tools = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            val gap = 24.dp.roundToPx()
            val edge = 8.dp.roundToPx()
            val above = anchor.y.roundToInt() - gap - tools.height
            val y = if (above >= 0) above else anchor.y.roundToInt() + gap
            layout(constraints.maxWidth, constraints.maxHeight) {
                tools.place(
                    x = (anchor.x.roundToInt() - tools.width / 2).coerceIn(edge, max(edge, constraints.maxWidth - tools.width - edge)),
                    y = y.coerceIn(0, max(0, constraints.maxHeight - tools.height))
                )
            }
        }
    ) { content() }
}

@Composable
private fun ItemToolbar(item: DiagramItem, onBoard: ((DesignerBoard) -> DesignerBoard) -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = Color.White, shadowElevation = 8.dp) {
        // Wraps its tools: a piece with only Delete gets a small box.
        Column(Modifier.wrapContentWidth().padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (item.kind.takesColor) {
                Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    DiagramColor.entries.forEach { color ->
                        val name = color.label()
                        Box(
                            Modifier.size(32.dp).clip(CircleShape)
                                .clickable(role = Role.RadioButton) { onBoard { it.setColor(item.id, color) } }
                                .semantics { contentDescription = name; selected = color == item.color },
                            contentAlignment = Alignment.Center
                        ) { Swatch(color, color == item.color) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.kind.takesLabel) {
                    Text(stringResource(Res.string.ed_label), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText, modifier = Modifier.padding(horizontal = 6.dp))
                    LabelField(item, onBoard)
                }
                if (item.kind.turns) {
                    TextButton(onClick = { onBoard { it.rotate(item.id, ROTATE_STEP) } }) {
                        Icon(painterResource(Res.drawable.ic_rotate), null, tint = DeepCarbon, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.ed_rotate), color = DeepCarbon)
                    }
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = { onBoard { it.delete(item.id) } }) {
                    Icon(painterResource(Res.drawable.ic_delete), stringResource(Res.string.ed_delete_item), tint = AlertRed, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** The selected item's tools beside the pitch, on a wide window. */
@Composable
private fun SelectedItemPane(state: ExerciseDesignerUiState, onBoard: ((DesignerBoard) -> DesignerBoard) -> Unit, modifier: Modifier) {
    val board = state.board
    val item = board.diagram.items.firstOrNull { it.id == board.selectedId }.takeUnless { state.playing }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StatsHeading(stringResource(Res.string.ed_selected_item))
        if (item == null) {
            Text(stringResource(Res.string.ed_select_help), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.background(TrayGrass, RoundedCornerShape(8.dp))) { ItemGlyph(item.kind, 40.dp, color = item.color) }
            Column {
                Text(listOfNotNull(item.kind.label(), item.label).joinToString(" "), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
                val steps = board.diagram.steps
                if (board.step > 0 && steps[board.step].positions[item.id] != steps[board.step - 1].positions[item.id]) {
                    Text(stringResource(Res.string.ed_moved_in_step, board.step + 1), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText)
                }
            }
        }
        if (item.kind.takesColor) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.ed_color), style = MaterialTheme.typography.labelLarge, color = DeepCarbon)
                DiagramColor.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pair.forEach { color ->
                            val on = color == item.color
                            Row(
                                Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (on) LocalClubPalette.current.accent.copy(alpha = 0.12f) else Color.Transparent)
                                    .clickable(role = Role.RadioButton) { onBoard { it.setColor(item.id, color) } }
                                    .semantics { selected = on }
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Swatch(color, on)
                                Text(color.label(), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Normal), color = DeepCarbon, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        if (item.kind.takesLabel) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.ed_label_help, DIAGRAM_LABEL_MAX), style = MaterialTheme.typography.labelLarge, color = DeepCarbon)
                key(item.id) { LabelField(item, onBoard) }
            }
        }
        if (item.kind.turns) {
            SecondaryButton(stringResource(Res.string.ed_rotate), onClick = { onBoard { it.rotate(item.id, ROTATE_STEP) } }, icon = Res.drawable.ic_rotate, neutral = true, height = 48.dp)
        }
        DestructiveButton(stringResource(Res.string.ed_delete_item), onClick = { onBoard { it.delete(item.id) } })
    }
}

/**
 * A player's label, on the board as it's typed. It keeps its own text, since the board trims it, and takes
 * no more characters than fit; an undo takes the selection off, and this field with it.
 */
@Composable
private fun LabelField(item: DiagramItem, onBoard: ((DesignerBoard) -> DesignerBoard) -> Unit) {
    var text by remember { mutableStateOf(item.label.orEmpty()) }
    val description = stringResource(Res.string.ed_label_help, DIAGRAM_LABEL_MAX)
    FormTextField(
        value = text,
        onValueChange = { typed ->
            if (typed.trim().visibleLength() <= DIAGRAM_LABEL_MAX) {
                text = typed
                onBoard { it.setLabel(item.id, typed) }
            }
        },
        label = null,
        enabled = true,
        keyboardType = KeyboardType.Text,
        modifier = Modifier.width(92.dp).semantics { contentDescription = description },
        imeAction = ImeAction.Done,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun Swatch(color: DiagramColor, selected: Boolean) {
    // A dark ring with a white gap round the chosen one.
    Box(Modifier.size(28.dp).then(if (selected) Modifier.border(2.dp, DeepCarbon, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(20.dp).background(color.color, CircleShape)
                .then(if (color == DiagramColor.WHITE) Modifier.border(1.dp, DeepCarbon.copy(alpha = 0.35f), CircleShape) else Modifier)
        )
    }
}

// ---- The tray ----

/** An item being dragged from the tray: [at] is where the finger is on the page. */
@Stable
private class TrayDrag {
    var kind by mutableStateOf<DiagramItemKind?>(null)
    var at by mutableStateOf(Offset.Zero)
    var page: LayoutCoordinates? = null
    var pitch: LayoutCoordinates? = null

    fun moveTo(point: Offset, from: LayoutCoordinates) {
        page?.takeIf { it.isAttached && from.isAttached }?.let { at = it.localPositionOf(from, point) }
    }

    /** Where on the pitch it was let go, or null outside it. */
    fun position(): DiagramPosition? {
        val page = page?.takeIf { it.isAttached } ?: return null
        val pitch = pitch?.takeIf { it.isAttached } ?: return null
        val size = pitch.size.toSize()
        return pitch.localPositionOf(page, at).takeIf { Rect(Offset.Zero, size).contains(it) }?.toPosition(size)
    }
}

private class TrayActions(
    val enabled: Boolean,
    val drag: TrayDrag,
    val onAdd: (DiagramItemKind) -> Unit,
    val onDrop: (DiagramItemKind, DiagramPosition) -> Unit
)

/** A row that scrolls sideways; an item dragged up goes to the pitch. */
@Composable
private fun TrayStrip(actions: TrayActions) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        DiagramItemKind.entries.forEach { TrayItem(it, actions, sideways = false, Modifier.width(66.dp)) }
    }
}

/** A grid that scrolls down; an item dragged sideways goes to the pitch. */
@Composable
private fun TrayPane(actions: TrayActions, modifier: Modifier, columns: Int) {
    Column(modifier.background(Color.White).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StatsHeading(stringResource(Res.string.ed_items))
        DiagramItemKind.entries.chunked(columns).forEach { row ->
            Row {
                row.forEach { TrayItem(it, actions, sideways = true, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text(stringResource(Res.string.ed_items_help), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText)
    }
}

@Composable
private fun TrayItem(kind: DiagramItemKind, actions: TrayActions, sideways: Boolean, modifier: Modifier) {
    val latest by rememberUpdatedState(actions)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val name = kind.label()
    val description = stringResource(Res.string.cd_ed_add_item, name)
    Column(
        modifier
            .onGloballyPositioned { coordinates = it }
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = actions.enabled, role = Role.Button) { actions.onAdd(kind) }
            .pointerInput(kind, actions.enabled, sideways) {
                if (!actions.enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Along the tray scrolls it; across it takes the item out.
                    val start = if (sideways) awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    else awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    val from = coordinates
                    if (start == null || from == null) return@awaitEachGesture
                    val taken = latest.drag
                    try {
                        taken.moveTo(start.position, from)
                        taken.kind = kind
                        val letGo = drag(start.id) { change ->
                            change.consume()
                            taken.moveTo(change.position, from)
                        }
                        if (letGo) taken.position()?.let { latest.onDrop(kind, it) }
                    } finally {
                        taken.kind = null
                    }
                }
            }
            .alpha(if (actions.enabled) 1f else 0.38f)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.background(TrayGrass, RoundedCornerShape(8.dp))) { ItemGlyph(kind, 36.dp) }
        Text(name, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 13.sp), color = DeepCarbon.copy(alpha = 0.75f), textAlign = TextAlign.Center)
    }
}

/** An item drawn to fit a square of [box]; a ladder lies down, to be bigger. */
@Composable
private fun ItemGlyph(kind: DiagramItemKind, box: Dp, modifier: Modifier = Modifier, color: DiagramColor? = null) {
    // The colour it's added with, unless given one.
    val item = remember(kind, color) {
        DesignerBoard.empty().add(kind, DiagramPosition(0.5f, 0.5f), id = "glyph").diagram.items.single().let { if (color != null) it.copy(color = color) else it }
    }
    val at = DiagramPosition(0.5f, 0.5f, if (kind == DiagramItemKind.LADDER) 90 else 0)
    Canvas(modifier.size(box)) {
        val longest = max(kind.shapeSize.width, kind.shapeSize.height)
        val side = size.width / density
        drawDiagramItem(item, at, selected = false, scale = min(side * 0.8f / longest, side / 34f))
    }
}

// ---- The steps ----

@Composable
private fun StepsRow(
    state: ExerciseDesignerUiState,
    onBoard: ((DesignerBoard) -> DesignerBoard) -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true
) {
    val board = state.board
    val steps = board.diagram.steps.size
    val full = steps >= DIAGRAM_MAX_STEPS
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showTitle) StatsHeading(stringResource(Res.string.ed_steps))
            val scroll = rememberScrollState()
            val chip = with(LocalDensity.current) { 46.dp.roundToPx() }
            // Keeps the current step in sight, with the one before it.
            LaunchedEffect(board.step, steps) { scroll.animateScrollTo((board.step - 1).coerceAtLeast(0) * chip) }
            Row(Modifier.weight(1f).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(steps) { index -> StepChip(index, index == board.step) { onBoard { it.goToStep(index).select(null) } } }
                val addColor = if (full) DeepCarbon.copy(alpha = 0.3f) else LocalClubPalette.current.accent
                Surface(onClick = { onBoard { it.addStep().select(null) } }, enabled = !full, shape = CircleShape, color = Color.White, border = BorderStroke(1.5.dp, addColor), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(Res.drawable.ic_add), stringResource(Res.string.cd_ed_add_step), tint = addColor, modifier = Modifier.size(20.dp))
                    }
                }
            }
            if (board.step > 0 && !state.playing) {
                IconButton(onClick = { onBoard { it.deleteStep(it.step).select(null) } }) {
                    Icon(painterResource(Res.drawable.ic_delete), stringResource(Res.string.cd_ed_delete_step, board.step + 1), tint = AlertRed, modifier = Modifier.size(20.dp))
                }
            }
            PlayPauseButton(playing = state.playing, onClick = { onBoard { it.select(null) }; onTogglePlay() }, enabled = steps > 1)
        }
        if (full) {
            Text(stringResource(Res.string.ed_steps_limit, DIAGRAM_MAX_STEPS), style = MaterialTheme.typography.bodySmall, color = AmberText, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp))
        }
    }
}

@Composable
private fun StepChip(index: Int, current: Boolean, onClick: () -> Unit) {
    val description = stringResource(Res.string.cd_ed_step, index + 1)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (current) DeepCarbon else Color.White,
        border = BorderStroke(1.dp, if (current) DeepCarbon else CarbonGray.copy(alpha = 0.25f)),
        modifier = Modifier.size(40.dp).semantics { contentDescription = description; selected = current }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text("${index + 1}", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = if (current) Color.White else DeepCarbon)
        }
    }
}

// ---- Text and places ----

@Composable
internal fun DiagramItemKind.label(): String = stringResource(
    when (this) {
        DiagramItemKind.PLAYER -> Res.string.item_player
        DiagramItemKind.GOALKEEPER -> Res.string.item_goalkeeper
        DiagramItemKind.BALL -> Res.string.item_ball
        DiagramItemKind.CONE -> Res.string.item_cone
        DiagramItemKind.DISC -> Res.string.item_disc
        DiagramItemKind.POLE -> Res.string.item_pole
        DiagramItemKind.MINI_GOAL -> Res.string.item_mini_goal
        DiagramItemKind.GOAL -> Res.string.item_goal
        DiagramItemKind.MANNEQUIN -> Res.string.item_mannequin
        DiagramItemKind.HURDLE -> Res.string.item_hurdle
        DiagramItemKind.LADDER -> Res.string.item_ladder
    }
)

@Composable
private fun DiagramColor.label(): String = stringResource(
    when (this) {
        DiagramColor.RED -> Res.string.color_red
        DiagramColor.BLUE -> Res.string.color_blue
        DiagramColor.YELLOW -> Res.string.color_yellow
        DiagramColor.ORANGE -> Res.string.color_orange
        DiagramColor.WHITE -> Res.string.color_white
        DiagramColor.BLACK -> Res.string.color_black
        DiagramColor.PURPLE -> Res.string.color_purple
        DiagramColor.PINK -> Res.string.color_pink
    }
)

/** Where a tapped item goes: the middle of the pitch, or the closest free place in rows round it. */
internal fun DesignerBoard.freeSpot(): DiagramPosition {
    val taken = diagram.steps[step].positions.values
    val across = listOf(0f, 0.12f, -0.12f, 0.24f, -0.24f, 0.36f, -0.36f)
    val down = listOf(0f, 0.1f, -0.1f, 0.2f, -0.2f, 0.3f, -0.3f)
    val spots = down.flatMap { y -> across.map { x -> DiagramPosition(0.5f + x, 0.5f + y) } }
    return spots.firstOrNull { spot -> taken.none { abs(it.x - spot.x) < 0.1f && abs(it.y - spot.y) < 0.08f } } ?: spots.first()
}
