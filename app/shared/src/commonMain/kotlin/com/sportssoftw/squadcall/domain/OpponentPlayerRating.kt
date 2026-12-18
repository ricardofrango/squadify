package com.sportssoftw.squadcall.domain

import kotlin.math.abs
import kotlin.math.roundToLong

/** The scout's rating of an opponent player: 0 to 10 with one decimal place (6.5, 7.0). */
object OpponentPlayerRating {
    /**
     * Reads a typed rating. Both a point and a comma are decimal marks ("6.5" and "6,5"). Null when the text
     * is not a number from 0 to 10, or has more than one decimal place.
     */
    fun parse(text: String): Double? {
        val value = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
        if (value.isNaN() || value < 0.0 || value > 10.0) return null
        val tenths = (value * 10).roundToLong()
        if (abs(value * 10 - tenths) > EPSILON) return null
        return tenths / 10.0
    }

    /** The rating with exactly one decimal place, as the lists and the form show it: "6.5", "7.0". */
    fun format(rating: Double): String {
        val tenths = (rating * 10).roundToLong()
        return "${tenths / 10}.${tenths % 10}"
    }

    private const val EPSILON = 1e-9
}
