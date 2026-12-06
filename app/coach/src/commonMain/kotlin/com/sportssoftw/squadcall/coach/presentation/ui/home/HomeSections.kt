package com.sportssoftw.squadcall.coach.presentation.ui.home

import com.sportssoftw.squadcall.model.SpaceAgeGroup
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.model.SpacePlan

/**
 * One age group on Home: its [item] (teams, next game, whether the plan locks it), the space it's in, whether
 * that space is the coach's own, and, on a shared one, whose it is ("de {ownerName}"). [isNew] marks one the
 * coach has just joined or created.
 */
data class HomeCard(
    val item: SpaceAgeGroup,
    val spaceId: String,
    val own: Boolean,
    val ownerName: String?,
    val plan: SpacePlan,
    val isNew: Boolean
)

/** Home's two sections: the age groups of the coach's own space, then the ones shared with them. */
data class HomeSections(val own: List<HomeCard>, val shared: List<HomeCard>) {
    /** The section titles only show when there are two sections to tell apart. */
    val showTitles: Boolean get() = own.isNotEmpty() && shared.isNotEmpty()
}

/**
 * Turns `/spaces` into [HomeSections]. Inside a section the age groups are sorted by name ([ageGroupNameOrder]),
 * the locked ones last. From an older server with no [SpaceAgeGroups.items] the cards are built from
 * [SpaceAgeGroups.ageGroups] and [SpaceAgeGroups.lockedAgeGroupIds], with no teams and no next game.
 */
fun homeSections(spaces: List<SpaceAgeGroups>, newAgeGroupIds: Set<String> = emptySet()): HomeSections {
    val cards = spaces.flatMap { space ->
        val items = space.items.ifEmpty {
            space.ageGroups.map { SpaceAgeGroup(it, teams = emptyList(), locked = it.id in space.lockedAgeGroupIds) }
        }
        items.map { item ->
            HomeCard(
                item = item,
                spaceId = space.space.id,
                own = space.isOwner,
                ownerName = if (space.isOwner) null else space.ownerName,
                plan = space.plan,
                isNew = item.ageGroup.id in newAgeGroupIds
            )
        }
    }
    val order = compareBy<HomeCard> { it.item.locked }.then(compareBy(ageGroupNameOrder()) { it.item.ageGroup.name })
    val (own, shared) = cards.partition { it.own }
    return HomeSections(own.sortedWith(order), shared.sortedWith(order))
}

/** What tapping a card on Home does. */
sealed interface HomeTap {
    /** The age group's screen. */
    data class Open(val ageGroupId: String) : HomeTap

    /** Locked by the coach's own plan: Plans, where they can change it. */
    data object Plans : HomeTap

    /** Locked by another coach's plan ([ownerName]'s): not theirs to change, so they're offered leaving it. */
    data class LockedShared(val ageGroupId: String, val ownerName: String?) : HomeTap
}

/** What tapping [card] does: the server's `locked` decides, the app never works out why. */
fun cardTap(card: HomeCard): HomeTap = when {
    !card.item.locked -> HomeTap.Open(card.item.ageGroup.id)
    card.own -> HomeTap.Plans
    else -> HomeTap.LockedShared(card.item.ageGroup.id, card.ownerName)
}

/** Age group names, case-insensitive, with runs of digits compared as numbers: "Sub 9" before "Sub 11". */
fun ageGroupNameOrder(): Comparator<String> = Comparator { a, b -> compareNatural(a.lowercase(), b.lowercase()) }

private fun compareNatural(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        if (a[i].isDigit() && b[j].isDigit()) {
            val endA = a.indexOfFirst(i) { !it.isDigit() }
            val endB = b.indexOfFirst(j) { !it.isDigit() }
            val numA = a.substring(i, endA).trimStart('0')
            val numB = b.substring(j, endB).trimStart('0')
            // Without leading zeros, a longer run is the bigger number.
            val byValue = if (numA.length != numB.length) numA.length.compareTo(numB.length) else numA.compareTo(numB)
            if (byValue != 0) return byValue
            i = endA
            j = endB
        } else {
            if (a[i] != b[j]) return a[i].compareTo(b[j])
            i++
            j++
        }
    }
    return (a.length - i).compareTo(b.length - j)
}

private inline fun String.indexOfFirst(from: Int, predicate: (Char) -> Boolean): Int {
    var k = from
    while (k < length && !predicate(this[k])) k++
    return k
}
