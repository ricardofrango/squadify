package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.presentation.navigation.CoachSignedInHome
import com.sportssoftw.squadcall.coach.presentation.navigation.coachPushLinkBackStack
import com.sportssoftw.squadcall.model.PushLink
import com.sportssoftw.squadcall.coach.presentation.ui.home.AddMenuItem
import com.sportssoftw.squadcall.coach.presentation.ui.home.CoachHomeUiState
import com.sportssoftw.squadcall.coach.presentation.ui.home.addMenuItems
import com.sportssoftw.squadcall.coach.presentation.ui.home.HomeTap
import com.sportssoftw.squadcall.coach.presentation.ui.home.LeaveAgeGroupDialog
import com.sportssoftw.squadcall.coach.presentation.ui.home.cardTap
import com.sportssoftw.squadcall.coach.presentation.ui.home.ageGroupNameOrder
import com.sportssoftw.squadcall.coach.presentation.ui.home.homeSections
import com.sportssoftw.squadcall.coach.presentation.ui.home.homeStateAfterReload
import com.sportssoftw.squadcall.model.SpaceAgeGroup
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.model.SpacePlan
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.navigation.Screen
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

// The coach app's home (REQUIREMENTS §5c): the age groups of the coach's own space and those shared with them,
// what tapping a card does, and where a tapped notification leads.
class CoachHomeTest {
    private fun space(id: String, name: String) =
        Club(id = id, name = name, status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL)

    private fun named(id: String, spaceId: String, name: String, year: Int = 2015) =
        AgeGroup(id = id, clubId = spaceId, name = name, seasonId = "s", startYear = year, endYear = year)

    private val mine = space("mine", "Fontelas FC")
    private val anas = space("anas", "Ana's team")

    private fun ownSpace(vararg names: String, locked: Set<String> = emptySet()) =
        spaceOf(mine, true, names.map { named(it, "mine", it) }, locked)

    private fun sharedSpace(vararg names: String) = spaceOf(anas, false, names.map { named(it, "anas", it) }, emptySet(), "Ana Silva")

    private fun spaceOf(space: Club, owner: Boolean, groups: List<AgeGroup>, locked: Set<String>, ownerName: String? = null) =
        SpaceAgeGroups(
            space, isOwner = owner, plan = SpacePlan("FREE"), ageGroups = groups, lockedAgeGroupIds = locked.toList(), ownerName = ownerName,
            items = groups.map { SpaceAgeGroup(it, teams = listOf("A"), locked = it.id in locked) }
        )

    private fun loaded(vararg spaces: SpaceAgeGroups) =
        CoachHomeUiState.Loaded(homeSections(spaces.toList()), spaces.firstOrNull { it.isOwner }, user = null)

    @Test
    fun ownThenSharedWithTitlesOnlyWhenBoth() {
        val both = homeSections(listOf(sharedSpace("Ana Sub 9"), ownSpace("Sub 9", "Sub 11")))
        assertEquals(2, both.own.size)
        assertEquals(1, both.shared.size)
        assertTrue(both.showTitles)
        assertTrue(both.own.all { it.own && it.spaceId == "mine" })
        assertEquals("Ana Silva", both.shared.single().ownerName)

        val onlyShared = homeSections(listOf(sharedSpace("Ana Sub 9")))
        assertTrue(onlyShared.own.isEmpty())
        assertFalse(onlyShared.showTitles)
    }

    @Test
    fun naturalOrderInsideASection() {
        val sections = homeSections(listOf(ownSpace("Povoense - Sub 11", "povoense - Sub 9", "CF Santa Iria - Sub 9")))
        assertEquals(
            listOf("CF Santa Iria - Sub 9", "povoense - Sub 9", "Povoense - Sub 11"),
            sections.own.map { it.item.ageGroup.name }
        )
    }

    @Test
    fun lockedLastInItsSection() {
        val sections = homeSections(listOf(ownSpace("A Sub 9", "Z Sub 9", locked = setOf("A Sub 9"))))
        assertEquals(listOf("Z Sub 9", "A Sub 9"), sections.own.map { it.item.ageGroup.name })
    }

    @Test
    fun ownerWithNoAgeGroupsIsNotANewcomer() {
        val owner = loaded(ownSpace())
        assertFalse(owner.isNewcomer)
        assertTrue(owner.ownerWithoutAgeGroups)
        assertTrue(owner.showsFab)

        val nobody = loaded()
        assertTrue(nobody.isNewcomer)
        assertFalse(nobody.showsFab)
    }

    @Test
    fun olderServerWithoutItems() {
        val older = SpaceAgeGroups(
            mine, isOwner = true, plan = SpacePlan("FREE"),
            ageGroups = listOf(named("ag-1", "mine", "Sub 9")), lockedAgeGroupIds = listOf("ag-1")
        )
        val card = homeSections(listOf(older)).own.single()
        assertTrue(card.item.teams.isEmpty())
        assertNull(card.item.nextMatch)
        assertTrue(card.item.locked)
    }

    @Test
    fun emptyMembershipIsIgnored() {
        assertTrue(loaded(sharedSpace()).isNewcomer)
    }

    @Test
    fun newIdsAreMarked() {
        val sections = homeSections(listOf(ownSpace("ag-1", "ag-2")), setOf("ag-1"))
        assertEquals(listOf(true, false), sections.own.map { it.isNew })
    }

    @Test
    fun lockedCardTaps() {
        val own = homeSections(listOf(ownSpace("open", "shut", locked = setOf("shut")))).own
        assertEquals(HomeTap.Open("open"), cardTap(own.first { it.item.ageGroup.id == "open" }))
        // Their own plan locks it: Plans, where they can change it.
        assertEquals(HomeTap.Plans, cardTap(own.first { it.item.ageGroup.id == "shut" }))

        val joaos = spaceOf(space("joaos", "João's team"), false, listOf(named("ag-j", "joaos", "Sub 9")), setOf("ag-j"), "João Pereira")
        // Another coach's plan locks it: not theirs to change, so they're offered leaving it.
        assertEquals(HomeTap.LockedShared("ag-j", "João Pereira"), cardTap(homeSections(listOf(joaos)).shared.single()))
    }

    @Test
    fun leavingNeedsThePasswordAndOneAtATime() {
        val dialog = LeaveAgeGroupDialog("ag-j")
        assertFalse(dialog.canLeave)
        assertTrue(dialog.copy(password = "secret").canLeave)
        assertFalse(dialog.copy(password = "secret", isLeaving = true).canLeave)
    }

    @Test
    fun aFailedRefreshKeepsTheContent() {
        val shown = loaded(ownSpace("Sub 9"))
        val fresh = loaded(ownSpace("Sub 9", "Sub 11"))
        // Pull down (or a reload after another screen) that fails: what was there stays.
        assertEquals(shown, homeStateAfterReload(shown, loaded = null, keepContent = true))
        // A first load, or Retry, that fails: the error.
        assertEquals(CoachHomeUiState.Failed, homeStateAfterReload(CoachHomeUiState.Loading, loaded = null, keepContent = false))
        // Nothing on screen to keep: the error too.
        assertEquals(CoachHomeUiState.Failed, homeStateAfterReload(CoachHomeUiState.Failed, loaded = null, keepContent = true))
        // It read: the new content.
        assertEquals(fresh, homeStateAfterReload(shown, loaded = fresh, keepContent = true))
    }

    @Test
    fun namesCompareNumbersAsNumbers() {
        val sorted = listOf("Sub 11", "sub 9", "Sub 10").sortedWith(ageGroupNameOrder())
        assertEquals(listOf("sub 9", "Sub 10", "Sub 11"), sorted)
    }

    @Test
    fun importOnlyWithASpace() {
        // Importing copies into the coach's own space: without one, only creating (which makes it) and joining.
        assertEquals(listOf(AddMenuItem.CREATE, AddMenuItem.JOIN), addMenuItems(null))
        assertEquals(listOf(AddMenuItem.CREATE, AddMenuItem.JOIN, AddMenuItem.IMPORT), addMenuItems(ownSpace("Sub 9")))
    }

    @Test
    fun signingInAlwaysOpensTheHome() = runTest {
        assertEquals(Screen.CoachHome, CoachSignedInHome.screen())
    }

    @Test
    fun aNotificationOpensOverHome() {
        // Home under the target, never the space's screen: that one is the owner's, and staff get notifications too.
        val home = listOf(Screen.CoachHome)
        assertEquals(home + Screen.MatchDetails("m"), coachPushLinkBackStack(PushLink.match("s", "m")))
        assertEquals(home + Screen.TeamDetails("t"), coachPushLinkBackStack(PushLink.team("s", "t")))
        assertEquals(home + Screen.AgeGroupDetails("a"), coachPushLinkBackStack(PushLink.ageGroup("s", "a")))
        // A link to a space alone (never sent by the coach server): Home.
        assertEquals(home, coachPushLinkBackStack(PushLink.club("s")))
    }
}
