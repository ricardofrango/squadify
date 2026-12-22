package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.model.DIAGRAM_MAX_ITEMS
import com.sportssoftw.squadcall.model.DIAGRAM_MAX_STEPS
import com.sportssoftw.squadcall.model.DiagramColor
import com.sportssoftw.squadcall.model.DiagramItem
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.DiagramStep
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.problem
import com.sportssoftw.squadcall.presentation.ui.training.designer.DesignerBoard
import com.sportssoftw.squadcall.presentation.ui.training.designer.pathsInto
import com.sportssoftw.squadcall.presentation.ui.training.designer.positionsAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The exercise designer's board: what each change does to the drawing, and how it plays.
class DesignerBoardTest {
    private val centre = DiagramPosition(0.5f, 0.5f)

    private fun boardWithPlayer() = DesignerBoard.empty().add(DiagramItemKind.PLAYER, centre, "p")

    private fun DesignerBoard.positionsOf(id: String) = diagram.steps.map { it.positions.getValue(id) }

    private fun DesignerBoard.labelOf(id: String) = diagram.items.first { it.id == id }.label

    /** One item, at each of these positions in turn. */
    private fun playing(vararg positions: DiagramPosition) = ExerciseDiagram(
        pitch = DiagramPitch.FULL,
        items = listOf(DiagramItem("a", DiagramItemKind.GOAL)),
        steps = positions.map { DiagramStep(mapOf("a" to it)) }
    )

    @Test
    fun addingOnALaterStepPlacesTheItemInEveryStep() {
        val board = DesignerBoard.empty().addStep().addStep()
        assertEquals(2, board.step)
        val at = DiagramPosition(0.3f, 0.4f)
        assertEquals(listOf(at, at, at), board.add(DiagramItemKind.CONE, at, "c").positionsOf("c"))
    }

    @Test
    fun itemsStartWithTheirKindsColour() {
        val expected = mapOf(
            DiagramItemKind.PLAYER to DiagramColor.BLUE,
            DiagramItemKind.GOALKEEPER to DiagramColor.YELLOW,
            DiagramItemKind.CONE to DiagramColor.ORANGE,
            DiagramItemKind.DISC to DiagramColor.ORANGE,
            DiagramItemKind.POLE to DiagramColor.ORANGE
        )
        for (kind in DiagramItemKind.entries) {
            assertEquals(expected[kind], DesignerBoard.empty().add(kind, centre).diagram.items.single().color, "$kind")
        }
    }

    @Test
    fun movingChangesOnlyTheCurrentStep() {
        val to = DiagramPosition(0.8f, 0.2f)
        val board = boardWithPlayer().addStep().addStep().goToStep(1).move("p", to)
        assertEquals(listOf(centre, to, centre), board.positionsOf("p"))
    }

    @Test
    fun movingAndTurningLeaveEachOtherAlone() {
        val board = DesignerBoard.empty().add(DiagramItemKind.GOAL, centre, "g").rotate("g", -90)
        assertEquals(DiagramPosition(0.5f, 0.5f, 270), board.positionsOf("g").single())
        assertEquals(DiagramPosition(0.1f, 0.2f, 270), board.move("g", DiagramPosition(0.1f, 0.2f)).positionsOf("g").single())
        assertEquals(0, board.rotate("g", 90).positionsOf("g").single().rotation)
    }

    @Test
    fun positionsAreClampedToThePitch() {
        val board = boardWithPlayer().move("p", DiagramPosition(1.4f, -0.2f))
        assertEquals(DiagramPosition(1f, 0f), board.positionsOf("p").single())
    }

    @Test
    fun aNewStepCopiesTheCurrentOne() {
        val moved = DiagramPosition(0.9f, 0.9f)
        val board = boardWithPlayer().addStep().move("p", moved).goToStep(0).addStep()
        assertEquals(1, board.step)
        assertEquals(listOf(centre, centre, moved), board.positionsOf("p"))
    }

    @Test
    fun stepOneCantBeDeleted() {
        val moved = DiagramPosition(0.9f, 0.9f)
        val board = boardWithPlayer().addStep().move("p", moved)
        assertEquals(board, board.deleteStep(0))
        val deleted = board.deleteStep(1)
        assertEquals(listOf(centre), deleted.positionsOf("p"))
        assertEquals(0, deleted.step)
    }

    @Test
    fun deletingAnEarlierStepStaysOnTheSameOne() {
        val moved = DiagramPosition(0.9f, 0.9f)
        val board = boardWithPlayer().addStep().addStep().move("p", moved).deleteStep(1)
        assertEquals(1, board.step)
        assertEquals(listOf(centre, moved), board.positionsOf("p"))
    }

    @Test
    fun noMoreThanTenStepsOrFortyItems() {
        var steps = boardWithPlayer()
        repeat(DIAGRAM_MAX_STEPS - 1) { steps = steps.addStep() }
        assertEquals(DIAGRAM_MAX_STEPS, steps.diagram.steps.size)
        assertEquals(steps, steps.addStep())

        var items = DesignerBoard.empty()
        repeat(DIAGRAM_MAX_ITEMS) { items = items.add(DiagramItemKind.DISC, centre) }
        assertEquals(DIAGRAM_MAX_ITEMS, items.diagram.items.size)
        assertEquals(items, items.add(DiagramItemKind.DISC, centre))
    }

    @Test
    fun deletingAnItemRemovesItFromEveryStep() {
        val board = boardWithPlayer().add(DiagramItemKind.BALL, centre, "b").addStep().select("p").delete("p")
        assertEquals(listOf("b"), board.diagram.items.map { it.id })
        assertTrue(board.diagram.steps.all { it.positions.keys == setOf("b") })
        assertNull(board.selectedId)
    }

    @Test
    fun labelsAreTrimmedAndCutToThreeCharacters() {
        val board = boardWithPlayer()
        assertEquals("7", board.setLabel("p", "  7 ").labelOf("p"))
        assertEquals("GK1", board.setLabel("p", "GK12").labelOf("p"))
        assertEquals("👍👍👍", board.setLabel("p", "👍👍👍👍").labelOf("p"))
        assertNull(board.setLabel("p", "7").setLabel("p", "  ").labelOf("p"))
    }

    @Test
    fun aCutLabelKeepsWholeEmojisAndNoTrailingSpace() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        val thumb = "👍\uD83C\uDFFD"
        val board = boardWithPlayer()
        assertEquals("$family$thumb$family", board.setLabel("p", "$family$thumb$family$thumb").labelOf("p"))
        assertEquals("AB", board.setLabel("p", "AB CD").labelOf("p"))
        assertNull(board.setLabel("p", "\u200D").labelOf("p")) // nothing the user can see
    }

    @Test
    fun coloursLabelsAndTurnsOnlyGoOnKindsThatTakeThem() {
        val board = boardWithPlayer().add(DiagramItemKind.BALL, centre, "b")
        assertEquals(board, board.setColor("b", DiagramColor.RED).setLabel("b", "7").rotate("b", 90))
        assertEquals(DiagramColor.RED, board.setColor("p", DiagramColor.RED).diagram.items.first().color)
    }

    @Test
    fun undoRestoresTheBoardBeforeTheLastChange() {
        val added = boardWithPlayer()
        val undone = added.move("p", DiagramPosition(0.9f, 0.1f)).undo()
        assertEquals(added, undone)
        assertTrue(undone.canUndo)
        assertTrue(undone.undo().isEmpty)
        assertFalse(undone.undo().canUndo)
    }

    @Test
    fun undoGoesBackFiftyChangesAndSkipsWhatChangedNothing() {
        var board = boardWithPlayer()
        repeat(60) { board = board.move("p", DiagramPosition(it / 100f, 0f)) }
        board = board.move("p", DiagramPosition(0.59f, 0f)).select("p").goToStep(0)
        var undone = 0
        while (board.canUndo) {
            board = board.undo()
            undone++
        }
        assertEquals(50, undone)
        assertEquals(DiagramPosition(0.09f, 0f), board.positionsOf("p").single())
    }

    @Test
    fun undoingANewStepOrItemLeavesNothingPointingAtIt() {
        val board = boardWithPlayer().addStep().undo()
        assertEquals(0, board.step)
        assertNull(boardWithPlayer().select("p").undo().selectedId)
    }

    @Test
    fun anEmptyBoardSavesNoDiagram() {
        assertTrue(DesignerBoard.empty().isEmpty)
        assertNull(DesignerBoard.empty().toDiagramOrNull())
        assertEquals(DesignerBoard.empty(), DesignerBoard.from(null))
        val diagram = boardWithPlayer().toDiagramOrNull()
        assertEquals(diagram, DesignerBoard.from(diagram).toDiagramOrNull())
    }

    @Test
    fun everyBoardMadeHereIsValid() {
        var board = DesignerBoard.empty()
        repeat(300) { i ->
            val kind = DiagramItemKind.entries[i % DiagramItemKind.entries.size]
            val id = "i${i / 2}"
            board = when (i % 9) {
                0, 1, 2 -> board.add(kind, DiagramPosition(i / 100f - 1f, i / 200f, i * 7 - 500), "i$i")
                3 -> board.addStep()
                4 -> board.move(id, DiagramPosition(1f - i / 50f, i / 90f, -i))
                5 -> board.rotate(id, i * 13 - 900).setLabel(id, " Nº $i ")
                6 -> board.setColor(id, DiagramColor.entries[i % 8]).goToStep(i % 12 - 1)
                7 -> if (i % 4 == 0) board.delete(id) else board.deleteStep(i % 11)
                else -> if (i % 5 == 0) board.undo() else board.setPitch(DiagramPitch.entries[i % 2])
            }
            assertNull(board.toDiagramOrNull()?.problem(), "after change $i")
            assertTrue(board.step in board.diagram.steps.indices, "after change $i")
        }
        assertNull(board.toDiagramOrNull()!!.problem())
    }

    @Test
    fun playbackGlidesBetweenSteps() {
        val diagram = playing(DiagramPosition(0f, 0.2f), DiagramPosition(1f, 0.2f))
        fun xAt(seconds: Float) = diagram.positionsAt(seconds).getValue("a").x
        assertEquals(0f, xAt(0f))
        assertEquals(0.5f, xAt(0.5f))
        assertEquals(1f, xAt(1f))
        assertEquals(0.5f, xAt(1.5f))
        assertEquals(0f, xAt(2f))
        assertEquals(0.5f, xAt(2.5f))
        assertEquals(0.25f, xAt(1.75f)) // on its way back to the first step
    }

    @Test
    fun rotationTurnsTheShortWay() {
        fun halfway(from: Int, to: Int) =
            playing(centre.copy(rotation = from), centre.copy(rotation = to)).positionsAt(0.5f).getValue("a").rotation
        assertEquals(0, halfway(350, 10))
        assertEquals(0, halfway(10, 350))
        assertEquals(45, halfway(0, 90))
    }

    @Test
    fun pathsShowWhatMovedSinceTheStepBefore() {
        val to = DiagramPosition(0.9f, 0.1f)
        val diagram = boardWithPlayer().add(DiagramItemKind.GOAL, centre, "g").addStep()
            .move("p", to).rotate("g", 90).diagram
        assertEquals(emptyList(), diagram.pathsInto(0))
        assertEquals(listOf(centre to to), diagram.pathsInto(1))
    }

    @Test
    fun addingGoesBackToTheFirstStep() {
        val board = boardWithPlayer().addStep().addStep()
        assertEquals(2, board.step)
        assertEquals(0, board.add(DiagramItemKind.CONE, DiagramPosition(0.2f, 0.2f), id = "c").step)
    }

    @Test
    fun removingAMovementPutsTheItemBackWhereItWas() {
        val board = boardWithPlayer().addStep().move("p", DiagramPosition(0.8f, 0.8f))
        assertEquals(1, board.diagram.pathsInto(1).size)
        val removed = board.removeMovement("p")
        assertTrue(removed.diagram.pathsInto(1).isEmpty())
        assertEquals(removed.diagram.steps[0].positions["p"]?.x, removed.diagram.steps[1].positions["p"]?.x)
    }

    @Test
    fun placingAnItemOnTheFirstStepCarriesItToEveryStepWithoutAMovement() {
        val placed = DiagramPosition(0.2f, 0.3f)
        val board = DesignerBoard.empty().addStep().addStep()
            .add(DiagramItemKind.PLAYER, centre, "p")
            .move("p", placed)
        assertEquals(listOf(placed, placed, placed), board.positionsOf("p"))
        assertTrue(board.diagram.pathsInto(1).isEmpty())
        assertTrue(board.diagram.pathsInto(2).isEmpty())
    }

    @Test
    fun aFirstStepMoveStopsAtTheFirstStepThatMovedTheItemItself() {
        val placed = DiagramPosition(0.2f, 0.3f)
        val own = DiagramPosition(0.9f, 0.9f)
        val board = boardWithPlayer().addStep().addStep().goToStep(2).move("p", own)
            .goToStep(0).move("p", placed)
        assertEquals(listOf(placed, placed, own), board.positionsOf("p"))
    }
}
