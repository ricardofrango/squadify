package com.sportssoftw.squadcall.presentation.ui.referencedplayers

import kotlin.test.Test
import kotlin.test.assertEquals

class ReferencedBirthYearOptionsTest {

    @Test
    fun `the year filter shows only when there are years to pick, or one is already picked`() {
        assertEquals(false, showsBirthYearFilter(years = emptyList(), selected = null))
        assertEquals(true, showsBirthYearFilter(years = listOf(2016), selected = null))
        // A picked year must stay clearable, even when the list is empty.
        assertEquals(true, showsBirthYearFilter(years = emptyList(), selected = 2016))
    }
}
