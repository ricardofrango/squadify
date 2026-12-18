package com.sportssoftw.squadcall.presentation.ui.matchreport

import com.sportssoftw.squadcall.domain.OpponentPlayerRating
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerInput
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary

/** The add-or-edit player form, as typed. Every field is optional; numbers stay text until checked. */
data class PlayerForm(
    val shirtNumber: String = "",
    val birthYear: String = "",
    val name: String = "",
    val position: OpponentPlayerPosition? = null,
    val notes: String = "",
    /** The scout's rating, as typed: 0 to 10 with one decimal place. */
    val rating: String = ""
) {
    /** Checks the form the way the server does (shirt 1-99, birth year 1900 to [currentYear], rating 0-10, one field at least). */
    fun toInput(currentYear: Int): PlayerFormResult {
        val shirt = shirtNumber.trim()
        val year = birthYear.trim()
        val name = name.trim().ifEmpty { null }
        val notes = notes.trim().ifEmpty { null }
        val ratingText = rating.trim()
        if (shirt.isEmpty() && year.isEmpty() && name == null && notes == null && position == null && ratingText.isEmpty()) {
            return PlayerFormResult.Invalid(SheetError.NO_FIELDS)
        }
        val rating = if (ratingText.isEmpty()) null
        else OpponentPlayerRating.parse(ratingText) ?: return PlayerFormResult.Invalid(SheetError.INVALID_RATING)
        val shirtNumber = if (shirt.isEmpty()) null
        else shirt.toIntOrNull()?.takeIf { it in 1..99 } ?: return PlayerFormResult.Invalid(SheetError.INVALID_NUMBER)
        val birthYear = if (year.isEmpty()) null
        else year.toIntOrNull()?.takeIf { it in 1900..currentYear } ?: return PlayerFormResult.Invalid(SheetError.INVALID_YEAR)
        return PlayerFormResult.Valid(OpponentPlayerInput(shirtNumber, name, birthYear, position, notes, rating))
    }

    companion object {
        fun from(player: OpponentPlayer) = PlayerForm(
            shirtNumber = player.shirtNumber?.toString().orEmpty(),
            birthYear = player.birthYear?.toString().orEmpty(),
            name = player.name.orEmpty(),
            position = player.position,
            notes = player.notes.orEmpty(),
            rating = player.rating?.let(OpponentPlayerRating::format).orEmpty()
        )
    }
}

sealed interface PlayerFormResult {
    data class Valid(val input: OpponentPlayerInput) : PlayerFormResult
    data class Invalid(val error: SheetError) : PlayerFormResult
}

/** Why the sheet can't save yet. [FAILED] is a server or network failure. */
enum class SheetError { NO_FIELDS, INVALID_NUMBER, INVALID_YEAR, INVALID_RATING, FAILED }

/**
 * The report's player sheet: adding a player to this game (saved players first, then a new one) or
 * editing one. [editing] is set when editing, and then only the form shows.
 */
data class OpponentPlayerSheet(
    val editing: OpponentPlayer? = null,
    /** Adding only: false is the pick step (saved players), true is the form for a new player. */
    val formOpen: Boolean = false,
    val query: String = "",
    val suggestions: List<OpponentPlayerSummary> = emptyList(),
    val form: PlayerForm = PlayerForm(),
    val saving: Boolean = false,
    /** Adding a saved player: the id whose link is on its way (its "+" shows a spinner), until it's in the game. */
    val linkingId: String? = null,
    val error: SheetError? = null
)

/** The game's list with [summary] added; a player already on it is replaced, and the list stays in shirt order. */
internal fun List<OpponentPlayerSummary>.withLinked(summary: OpponentPlayerSummary): List<OpponentPlayerSummary> =
    (filterNot { it.player.id == summary.player.id } + summary).sortedBy { it.player.shirtNumber ?: Int.MAX_VALUE }

/** The list without the player that was taken off this game. */
internal fun List<OpponentPlayerSummary>.withoutPlayer(playerId: String): List<OpponentPlayerSummary> =
    filterNot { it.player.id == playerId }

/** The list with the edited [player] in place of its old version, keeping its games seen. */
internal fun List<OpponentPlayerSummary>.replaced(player: OpponentPlayer): List<OpponentPlayerSummary> =
    map { if (it.player.id == player.id) it.copy(player = player) else it }
