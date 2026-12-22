package com.sportssoftw.squadcall.presentation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.sportssoftw.squadcall.model.DiagramItem
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.DiagramStep
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.ui.training.designer.itemAt
import com.sportssoftw.squadcall.presentation.ui.training.designer.pitchAspect
import com.sportssoftw.squadcall.presentation.ui.training.designer.toOffset
import com.sportssoftw.squadcall.presentation.ui.training.designer.toPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// Where an exercise's drawing puts things on screen, and what a touch on it means.
class DiagramGeometryTest {
    private val pitch = Size(400f, 600f)

    @Test
    fun aspects() {
        assertEquals(0.648f, pitchAspect(SportType.FOOTBALL, DiagramPitch.FULL), 0.001f)
        assertEquals(1.295f, pitchAspect(SportType.FOOTBALL, DiagramPitch.HALF), 0.001f)
        assertEquals(0.5f, pitchAspect(SportType.FUTSAL, DiagramPitch.FULL), 0.001f)
        assertEquals(1f, pitchAspect(SportType.FUTSAL, DiagramPitch.HALF), 0.001f)
    }

    @Test
    fun offsetsRoundTrip() {
        val position = DiagramPosition(0.25f, 0.75f)
        assertEquals(Offset(100f, 450f), position.toOffset(pitch))
        assertEquals(position, Offset(100f, 450f).toPosition(pitch))
    }

    @Test
    fun aTouchOutsideIsClamped() {
        assertEquals(DiagramPosition(0f, 1f), Offset(-20f, 700f).toPosition(pitch))
    }

    @Test
    fun aTouchFindsTheClosestItemAndTheTopOneWhenTheyOverlap() {
        val diagram = drawing(
            "under" to DiagramPosition(0.5f, 0.5f),
            "over" to DiagramPosition(0.5f, 0.5f),
            "beside" to DiagramPosition(0.6f, 0.5f) // 40 to the right
        )
        assertEquals("over", diagram.itemAt(Offset(200f, 300f), 0, pitch, unit = 1f, touch = 24f))
        assertEquals("beside", diagram.itemAt(Offset(225f, 300f), 0, pitch, unit = 1f, touch = 24f))
        assertNull(diagram.itemAt(Offset(200f, 330f), 0, pitch, unit = 1f, touch = 24f))
    }

    @Test
    fun aTurnedItemIsTouchedWhereItsDrawn() {
        val across = drawing("ladder" to DiagramPosition(0.5f, 0.5f, rotation = 90), kind = DiagramItemKind.LADDER)
        assertEquals("ladder", across.itemAt(Offset(222f, 300f), 0, pitch, unit = 1f, touch = 8f))
        assertNull(across.itemAt(Offset(200f, 322f), 0, pitch, unit = 1f, touch = 8f))
    }

    private fun drawing(vararg items: Pair<String, DiagramPosition>, kind: DiagramItemKind = DiagramItemKind.PLAYER) =
        ExerciseDiagram(
            pitch = DiagramPitch.FULL,
            items = items.map { (id, _) -> DiagramItem(id, kind) },
            steps = listOf(DiagramStep(items.toMap()))
        )
}
