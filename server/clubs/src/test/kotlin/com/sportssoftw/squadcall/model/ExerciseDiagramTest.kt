package com.sportssoftw.squadcall.model

import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

// The rules of an exercise's drawing, which the server checks on save.
class ExerciseDiagramTest {

    private val valid = ExerciseDiagram(
        pitch = DiagramPitch.HALF,
        items = listOf(
            DiagramItem("a", DiagramItemKind.PLAYER, DiagramColor.RED, "7"),
            DiagramItem("b", DiagramItemKind.PLAYER, DiagramColor.BLUE)
        ),
        steps = listOf(
            DiagramStep(mapOf("a" to DiagramPosition(0.2f, 0.3f), "b" to DiagramPosition(0.6f, 0.7f))),
            DiagramStep(mapOf("a" to DiagramPosition(0.4f, 0.5f), "b" to DiagramPosition(0.6f, 0.2f, rotation = 90)))
        )
    )

    /** A drawing of just [items], each in the middle of the pitch. */
    private fun diagramOf(vararg items: DiagramItem) = ExerciseDiagram(
        pitch = DiagramPitch.FULL,
        items = items.toList(),
        steps = listOf(DiagramStep(items.associate { it.id to DiagramPosition(0.5f, 0.5f) }))
    )

    private fun withLabel(label: String) = diagramOf(DiagramItem("a", DiagramItemKind.PLAYER, label = label))

    private fun at(position: DiagramPosition) =
        diagramOf(DiagramItem("a", DiagramItemKind.GOAL)).copy(steps = listOf(DiagramStep(mapOf("a" to position))))

    @Test
    fun aValidDiagramHasNoProblem() {
        assertNull(valid.problem())
    }

    @Test
    fun needsAnItemAndAStep() {
        assertNotNull(diagramOf().problem())
        assertNotNull(valid.copy(steps = emptyList()).problem())
    }

    @Test
    fun refusesMoreThanTenStepsOrFortyItems() {
        fun steps(count: Int) = valid.copy(steps = List(count) { valid.steps.first() })
        fun items(count: Int) = diagramOf(*Array(count) { DiagramItem("i$it", DiagramItemKind.CONE) })
        assertNull(steps(10).problem())
        assertNotNull(steps(11).problem())
        assertNull(items(40).problem())
        assertNotNull(items(41).problem())
    }

    @Test
    fun itemIdsAreUnique() {
        assertNotNull(diagramOf(DiagramItem("a", DiagramItemKind.BALL), DiagramItem("a", DiagramItemKind.CONE)).problem())
    }

    @Test
    fun colourOnlyOnKindsThatTakeOne() {
        assertNotNull(diagramOf(DiagramItem("a", DiagramItemKind.BALL, DiagramColor.RED)).problem())
        assertNull(diagramOf(DiagramItem("a", DiagramItemKind.CONE, DiagramColor.RED)).problem())
    }

    @Test
    fun labelOnlyOnPlayersAndAtMostThreeCharacters() {
        assertNotNull(diagramOf(DiagramItem("a", DiagramItemKind.CONE, label = "7")).problem())
        assertNull(diagramOf(DiagramItem("a", DiagramItemKind.GOALKEEPER, label = "GK")).problem())
        assertNull(withLabel("  7 ").problem())
        assertNotNull(withLabel("GK12").problem())
        assertNull(withLabel("👍👍👍").problem())
        assertNotNull(withLabel("👍👍👍👍").problem())
        assertNotNull(withLabel("   ").problem())
    }

    @Test
    fun visibleLengthCountsWhatTheUserSees() {
        assertEquals(0, "".visibleLength())
        assertEquals(4, "GK12".visibleLength())
        assertEquals(2, "👍👍".visibleLength())
        assertEquals(1, "👍\uD83C\uDFFD".visibleLength()) // with a skin tone
        assertEquals(1, "\u2764\uFE0F".visibleLength()) // a heart and its variation selector
        assertEquals(1, "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67".visibleLength()) // a family, joined
        assertEquals(2, "\uD83C\uDDF5\uD83C\uDDF9\uD83C\uDDEA\uD83C\uDDF8".visibleLength()) // two flags
        assertEquals(1, "e\u0301".visibleLength()) // an e and its accent
    }

    @Test
    fun everyStepPlacesEveryItemAndNoOther() {
        val first = valid.steps.first()
        assertNotNull(valid.copy(steps = listOf(first, DiagramStep(first.positions - "b"))).problem())
        assertNotNull(valid.copy(steps = listOf(first, DiagramStep(first.positions + ("z" to DiagramPosition(0.5f, 0.5f))))).problem())
    }

    @Test
    fun positionsInsideThePitch() {
        assertNotNull(at(DiagramPosition(1.01f, 0.5f)).problem())
        assertNotNull(at(DiagramPosition(0.5f, -0.01f)).problem())
        assertNotNull(at(DiagramPosition(Float.NaN, 0.5f)).problem())
        assertNull(at(DiagramPosition(0f, 1f)).problem())
        assertNull(at(DiagramPosition(0.5f, 0.5f, rotation = 359)).problem())
        assertNotNull(at(DiagramPosition(0.5f, 0.5f, rotation = 360)).problem())
        assertNotNull(at(DiagramPosition(0.5f, 0.5f, rotation = -1)).problem())
    }

    @Test
    fun onlyVersionOne() {
        assertNotNull(valid.copy(version = 2).problem())
    }

    @Test
    fun roundTripsAsJson() {
        assertEquals(valid, Json.decodeFromString<ExerciseDiagram>(Json.encodeToString(valid)))
    }
}
