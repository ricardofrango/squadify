package com.sportssoftw.squadcall.presentation.ui.callup

import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.model.FullStatsQuery
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.PlayerPosition
import com.sportssoftw.squadcall.model.table
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** The periods the call-up table's rankings can cover. */
enum class CallUpPeriod { LAST_7_DAYS, LAST_MONTH, SEASON, CUSTOM }

/**
 * The first and last day of the period, `null` for an open end. Today counts: the last 7 days are
 * today - 6 to today and the last month is the rolling 30 days. The season is open on both ends because
 * the full-stats data is already one season.
 */
fun CallUpPeriod.range(today: LocalDate, customFrom: LocalDate?, customTo: LocalDate?): Pair<LocalDate?, LocalDate?> = when (this) {
    CallUpPeriod.LAST_7_DAYS -> today.minus(DatePeriod(days = 6)) to today
    CallUpPeriod.LAST_MONTH -> today.minus(DatePeriod(days = 29)) to today
    CallUpPeriod.SEASON -> null to null
    CallUpPeriod.CUSTOM -> customFrom to customTo
}

enum class CallUpColumn { NAME, POSITION, RANKING }

data class CallUpOrder(val column: CallUpColumn, val descending: Boolean)

/** The table opens on the best-ranked first when rankings are shown, otherwise grouped by position. */
fun defaultCallUpOrder(showRankings: Boolean): CallUpOrder =
    if (showRankings) CallUpOrder(CallUpColumn.RANKING, descending = true) else CallUpOrder(CallUpColumn.POSITION, descending = false)

/** Tapping the current column's header reverses it; another column starts best-first (ranking) or A-Z (name, position). */
fun CallUpOrder.tapped(column: CallUpColumn): CallUpOrder =
    if (column == this.column) copy(descending = !descending)
    else CallUpOrder(column, descending = column == CallUpColumn.RANKING)

data class CallUpTableRow(val player: Player, val ranking: Double?, val starter: Boolean)

/** Each pool player's final rating over the period, age group wide and for every game type. */
fun FullStatsData.finalRankings(from: LocalDate?, to: LocalDate?): Map<String, Double?> =
    table(FullStatsQuery(from = from, to = to)).rows.associate { it.player.id to it.finalRating }

private val Player.fullName: String get() = "$firstName $lastName"

/**
 * The rows to show: [candidates] narrowed to [position] (`null` is everyone, so players with no position
 * only show then) and sorted by [order]. Ties sort by full name, ignoring case. An unrated player, or one
 * with no position, is last in both directions. Who is a starter or ticked never changes the order.
 */
fun callUpRows(
    candidates: List<Player>,
    rankings: Map<String, Double?>,
    starterIds: Set<String>,
    position: PlayerPosition?,
    order: CallUpOrder
): List<CallUpTableRow> {
    val rows = candidates
        .filter { position == null || it.position == position }
        .map { CallUpTableRow(it, rankings[it.id], it.id in starterIds) }
    val byName = compareBy<CallUpTableRow, String>(String.CASE_INSENSITIVE_ORDER) { it.player.fullName }
    val primary: Comparator<CallUpTableRow> = when (order.column) {
        CallUpColumn.NAME -> byName.let { if (order.descending) it.reversed() else it }
        CallUpColumn.POSITION -> nullsLast(order.descending) { it.player.position?.ordinal?.toDouble() }
        CallUpColumn.RANKING -> nullsLast(order.descending) { it.ranking }
    }
    return rows.sortedWith(primary.thenComparing(byName))
}

/** Compares a value that may be missing: missing is last whichever way the rest goes. */
private fun nullsLast(descending: Boolean, value: (CallUpTableRow) -> Double?): Comparator<CallUpTableRow> = Comparator { a, b ->
    val x = value(a)
    val y = value(b)
    when {
        x == null && y == null -> 0
        x == null -> 1
        y == null -> -1
        descending -> y.compareTo(x)
        else -> x.compareTo(y)
    }
}

/** The starters who are no longer ticked: they leave the starting team with the call-up. */
fun startersLeaving(starterIds: Set<String>, selectedIds: Set<String>): Set<String> = starterIds - selectedIds
