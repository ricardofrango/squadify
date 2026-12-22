package com.sportssoftw.squadcall.presentation.ui.training.designer

import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.ExerciseDiagram
import kotlin.math.roundToInt

/**
 * Where every item is [seconds] into the animation: a step a second, with the items gliding from one to
 * the next, and from the last back to the first. It loops every `steps.size` seconds.
 */
fun ExerciseDiagram.positionsAt(seconds: Float): Map<String, DiagramPosition> {
    val time = seconds.mod(steps.size.toFloat())
    val from = time.toInt().coerceAtMost(steps.lastIndex)
    val next = steps[(from + 1) % steps.size].positions
    return steps[from].positions.mapValues { (id, position) ->
        position.towards(next[id] ?: position, time - from)
    }
}

/** An item's movement into a step: from where it was the step before, to where it is now. */
data class Movement(val id: String, val from: DiagramPosition, val to: DiagramPosition)

/** The movements into [step] from the one before; none for the first. */
fun ExerciseDiagram.movementsInto(step: Int): List<Movement> {
    if (step !in 1..steps.lastIndex) return emptyList()
    val before = steps[step - 1].positions
    return steps[step].positions.mapNotNull { (id, to) ->
        before[id]?.takeIf { it.x != to.x || it.y != to.y }?.let { Movement(id, it, to) }
    }
}

fun ExerciseDiagram.pathsInto(step: Int): List<Pair<DiagramPosition, DiagramPosition>> =
    movementsInto(step).map { it.from to it.to }

/** [fraction] of the way to [other], in a straight line and turning the short way round. */
private fun DiagramPosition.towards(other: DiagramPosition, fraction: Float): DiagramPosition {
    val turn = (other.rotation - rotation + 180).mod(360) - 180
    return DiagramPosition(
        x = x + (other.x - x) * fraction,
        y = y + (other.y - y) * fraction,
        rotation = (rotation + (turn * fraction).roundToInt()).mod(360)
    )
}
