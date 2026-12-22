package com.sportssoftw.squadcall.presentation.ui.training.designer

import com.sportssoftw.squadcall.model.DIAGRAM_LABEL_MAX
import com.sportssoftw.squadcall.model.DIAGRAM_MAX_ITEMS
import com.sportssoftw.squadcall.model.DIAGRAM_MAX_STEPS
import com.sportssoftw.squadcall.model.DiagramColor
import com.sportssoftw.squadcall.model.DiagramItem
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.DiagramStep
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.visibleLength
import kotlin.uuid.Uuid

/** How many changes can be undone. */
private const val HISTORY_MAX = 50

/**
 * The exercise designer's board: the drawing, the step shown and the item selected. Every change gives
 * a new board that can [undo] it; one that changes nothing (an unknown item, a limit reached) gives the
 * same board. Whatever is done here, the drawing keeps the rules of `ExerciseDiagram.problem()`.
 */
data class DesignerBoard(
    val diagram: ExerciseDiagram,
    val step: Int = 0,
    val selectedId: String? = null,
    private val history: List<ExerciseDiagram> = emptyList()
) {
    val isEmpty: Boolean get() = diagram.items.isEmpty()
    val canUndo: Boolean get() = history.isNotEmpty()

    /** What to save: null when nothing was drawn. */
    fun toDiagramOrNull(): ExerciseDiagram? = diagram.takeUnless { isEmpty }

    fun setPitch(pitch: DiagramPitch): DesignerBoard = changed(diagram.copy(pitch = pitch))

    /** Adds an item at the same spot in every step. */
    fun add(kind: DiagramItemKind, at: DiagramPosition, id: String = Uuid.random().toString()): DesignerBoard {
        if (diagram.items.size >= DIAGRAM_MAX_ITEMS || diagram.items.any { it.id == id }) return this
        val position = at.clamped()
        // Back to the first step: the piece goes where it's put there, not as a movement from the spot it was added at.
        return changed(
            diagram.copy(
                items = diagram.items + DiagramItem(id, kind, kind.defaultColor()),
                steps = diagram.steps.map { DiagramStep(it.positions + (id to position)) }
            ),
            step = 0
        )
    }

    /** Moves an item in the current step, keeping the way it's turned ([to]'s rotation isn't used). */
    fun move(id: String, to: DiagramPosition): DesignerBoard =
        reposition(id) { to.copy(rotation = it.rotation).clamped() }

    fun setColor(id: String, color: DiagramColor): DesignerBoard =
        changeItem(id) { if (it.kind.takesColor) it.copy(color = color) else it }

    /** Trimmed and cut to what fits; a blank label removes it. */
    fun setLabel(id: String, label: String): DesignerBoard =
        changeItem(id) { if (it.kind.takesLabel) it.copy(label = label.toDiagramLabel()) else it }

    /** Takes back a movement into the current step: the item stays where it was the step before. */
    fun removeMovement(id: String): DesignerBoard {
        if (step == 0) return this
        val before = diagram.steps[step - 1].positions[id] ?: return this
        return reposition(id) { before }
    }

    /** Turns an item by [degrees] more, clockwise, in the current step. */
    fun rotate(id: String, degrees: Int): DesignerBoard {
        if (diagram.items.none { it.id == id && it.kind.turns }) return this
        return reposition(id) { it.copy(rotation = it.rotation + degrees.mod(360)).clamped() }
    }

    fun delete(id: String): DesignerBoard = changed(
        diagram.copy(
            items = diagram.items.filter { it.id != id },
            steps = diagram.steps.map { DiagramStep(it.positions - id) }
        )
    )

    /** Adds a copy of the current step after it, and goes to it. */
    fun addStep(): DesignerBoard {
        if (diagram.steps.size >= DIAGRAM_MAX_STEPS) return this
        val steps = diagram.steps.toMutableList().apply { add(step + 1, diagram.steps[step]) }
        return changed(diagram.copy(steps = steps), step = step + 1)
    }

    /** The first step is the starting picture, so it stays. */
    fun deleteStep(index: Int): DesignerBoard {
        if (index !in 1..diagram.steps.lastIndex) return this
        val steps = diagram.steps.filterIndexed { i, _ -> i != index }
        return changed(diagram.copy(steps = steps), step = if (step >= index) step - 1 else step)
    }

    fun select(id: String?): DesignerBoard = copy(selectedId = id.ifOn(diagram))

    fun goToStep(index: Int): DesignerBoard = copy(step = index.coerceIn(diagram.steps.indices))

    fun undo(): DesignerBoard {
        val before = history.lastOrNull() ?: return this
        return DesignerBoard(
            diagram = before,
            step = step.coerceIn(before.steps.indices),
            selectedId = selectedId.ifOn(before),
            history = history.dropLast(1)
        )
    }

    private fun changeItem(id: String, change: (DiagramItem) -> DiagramItem): DesignerBoard =
        changed(diagram.copy(items = diagram.items.map { if (it.id == id) change(it) else it }))

    /**
     * Changes the item in the current step. On the first step, the later steps that haven't moved it yet
     * follow, up to the first one that has, so placing an item there doesn't animate from its old spot.
     */
    private fun reposition(id: String, change: (DiagramPosition) -> DiagramPosition): DesignerBoard {
        val position = diagram.steps[step].positions[id] ?: return this
        val moved = change(position)
        val followers = if (step == 0) diagram.steps.drop(1).takeWhile { it.positions[id] == position }.size else 0
        val steps = diagram.steps.mapIndexed { i, it ->
            if (i == step || i in 1..followers) DiagramStep(it.positions + (id to moved)) else it
        }
        return changed(diagram.copy(steps = steps))
    }

    private fun changed(new: ExerciseDiagram, step: Int = this.step): DesignerBoard {
        if (new == diagram) return this
        return DesignerBoard(new, step, selectedId.ifOn(new), (history + diagram).takeLast(HISTORY_MAX))
    }

    companion object {
        fun empty(pitch: DiagramPitch = DiagramPitch.FULL): DesignerBoard =
            DesignerBoard(ExerciseDiagram(pitch = pitch, items = emptyList(), steps = listOf(DiagramStep(emptyMap()))))

        /** The board to edit a stored drawing, or an empty one when the exercise has none. */
        fun from(diagram: ExerciseDiagram?): DesignerBoard = diagram?.let { DesignerBoard(it) } ?: empty()
    }
}

/** Kept inside the pitch, with the rotation from 0 to 359. */
fun DiagramPosition.clamped(): DiagramPosition =
    DiagramPosition(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), rotation.mod(360))

private fun String?.ifOn(diagram: ExerciseDiagram): String? = takeIf { id -> diagram.items.any { it.id == id } }

private fun DiagramItemKind.defaultColor(): DiagramColor? = when (this) {
    DiagramItemKind.PLAYER -> DiagramColor.BLUE
    DiagramItemKind.GOALKEEPER -> DiagramColor.YELLOW
    DiagramItemKind.CONE, DiagramItemKind.DISC, DiagramItemKind.POLE -> DiagramColor.ORANGE
    DiagramItemKind.BALL, DiagramItemKind.MINI_GOAL, DiagramItemKind.GOAL,
    DiagramItemKind.MANNEQUIN, DiagramItemKind.HURDLE, DiagramItemKind.LADDER -> null
}

/** The longest start of the text the user sees as [DIAGRAM_LABEL_MAX] characters, never cutting an emoji. */
private fun String.toDiagramLabel(): String? {
    val text = trim()
    var end = 0
    while (end < text.length) {
        val isPair = text[end].isHighSurrogate() && end + 1 < text.length && text[end + 1].isLowSurrogate()
        val next = end + if (isPair) 2 else 1
        if (text.substring(0, next).visibleLength() > DIAGRAM_LABEL_MAX) break
        end = next
    }
    return text.substring(0, end).trimEnd().takeIf { it.visibleLength() > 0 }
}
