package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.presentation.ui.training.filterLibrary
import kotlin.test.Test
import kotlin.test.assertEquals

// The exercise library (design 39h): search, and what's already in the session.
class ExerciseLibraryTest {
    private val rondo = TrainingExercise("e1", "ag", "Rondo 4v1", "Possession in a 10×10 square")
    private val sprints = TrainingExercise("e2", "ag", "Box to box sprints", "Recovery runs")

    @Test
    fun searchMatchesNameOrDescriptionAndHidesTheSessionsOwn() {
        assertEquals(listOf(sprints), filterLibrary(listOf(rondo, sprints), "recovery", emptySet()))
        assertEquals(listOf(rondo), filterLibrary(listOf(rondo, sprints), "RONDO", emptySet()))
        assertEquals(listOf(sprints), filterLibrary(listOf(rondo, sprints), "", setOf("e1")))
    }
}
