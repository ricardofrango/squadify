package com.sportssoftw.squadcall.model

import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.assertEquals

// The two servers are deployed separately: a bundle from one without the exercise designer must still import.
class BundleExerciseJsonTest {

    @Test
    fun anExerciseFromBeforeTheDesignerStillDecodes() {
        val old = """{"id":"e1","name":"Rondo","description":null,"durationMinutes":15,"objectives":"Passing"}"""

        val expected = BundleExercise(
            id = "e1", name = "Rondo", description = null, durationMinutes = 15, objectives = "Passing",
            playersNeeded = null, areaLengthM = null, areaWidthM = null, diagram = null,
            tags = emptyList(), format = null, ageFrom = null, ageTo = null
        )
        assertEquals(expected, Json.decodeFromString<BundleExercise>(old))
    }
}
