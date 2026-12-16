package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.presentation.ui.livematch.DisplayEvent
import com.sportssoftw.squadcall.presentation.ui.livematch.EventFilter
import com.sportssoftw.squadcall.presentation.ui.livematch.EventFilterType
import com.sportssoftw.squadcall.presentation.ui.livematch.EventsFilterPlayer
import com.sportssoftw.squadcall.presentation.ui.livematch.FilterSide
import com.sportssoftw.squadcall.presentation.ui.livematch.buildDisplayEvents
import com.sportssoftw.squadcall.presentation.ui.livematch.filtered
import com.sportssoftw.squadcall.presentation.ui.livematch.orderedTypes
import com.sportssoftw.squadcall.presentation.ui.livematch.typeCounts
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.*
import kotlin.time.Instant

/*
 * The Events tab's filter (TECHNICAL_DECISIONS.md §99, design "Eventos com filtro", option A): a row of chips
 * above the list, a status line while a filter is on, and a sheet to pick a player. Both the live console
 * (dark) and a finished match (light) use it; the logic is EventsFilter.kt.
 */

/** The colours of the filter on the live console's dark screen or a finished match's light one. */
private class FilterPalette(val dark: Boolean) {
    val text = if (dark) Color.White else DeepCarbon
    val secondary = text.copy(alpha = 0.62f)
    val hairline = if (dark) Color.White.copy(alpha = 0.08f) else CarbonGray.copy(alpha = 0.10f)
    val separator = if (dark) Color.White.copy(alpha = 0.16f) else CarbonGray.copy(alpha = 0.18f)
    val offBorder = if (dark) Color.White.copy(alpha = 0.24f) else CarbonGray.copy(alpha = 0.20f)
    val selectedFill = if (dark) Color(0xFF2E7D32).copy(alpha = 0.30f) else Color(0xFFE8F5E9)
    val selectedBorder = if (dark) Color(0xFF4CAF50) else Color(0xFF2E7D32)
    val selectedText = if (dark) Color.White else Color(0xFF1B5E20)
    val accentText = if (dark) Color(0xFF81C784) else Color(0xFF1B5E20)
    val outline = if (dark) Color.White.copy(alpha = 0.28f) else CarbonGray.copy(alpha = 0.22f)
    val emptyCircle = if (dark) Color.White.copy(alpha = 0.08f) else CarbonGray.copy(alpha = 0.06f)
    val sheet = if (dark) CarbonGray else Color.White
    val badgeFill = if (dark) Color(0xFF2E7D32).copy(alpha = 0.28f) else Color(0xFF2E7D32).copy(alpha = 0.14f)
    val badgeText = if (dark) Color(0xFFA5D6A7) else Color(0xFF1B5E20)
    val radio = if (dark) Color(0xFF66BB6A) else Color(0xFF2E7D32)
}

private val Tabular = TextStyle(fontFeatureSettings = "tnum")

private fun EventFilterType.icon(): DrawableResource = when (this) {
    EventFilterType.GOALS -> Res.drawable.ic_ev_goals
    EventFilterType.SUBSTITUTIONS -> Res.drawable.ic_ev_subs
    EventFilterType.CARDS -> Res.drawable.ic_ev_cards
    EventFilterType.SHOTS -> Res.drawable.ic_ev_shots
    EventFilterType.FOULS -> Res.drawable.ic_ev_fouls
    EventFilterType.CORNERS -> Res.drawable.ic_ev_corners
}

private fun EventFilterType.label(): StringResource = when (this) {
    EventFilterType.GOALS -> Res.string.ef_type_goals
    EventFilterType.SUBSTITUTIONS -> Res.string.ef_type_subs
    EventFilterType.CARDS -> Res.string.ef_type_cards
    EventFilterType.SHOTS -> Res.string.ef_type_shots
    EventFilterType.FOULS -> Res.string.ef_type_fouls
    EventFilterType.CORNERS -> Res.string.ef_type_corners
}

private fun FilterSide.label(): StringResource = when (this) {
    FilterSide.BOTH -> Res.string.ef_side_both
    FilterSide.US -> Res.string.ef_side_us
    FilterSide.OPPONENT -> Res.string.ef_side_opponent
}

/**
 * The chips over the Events list, and below them, while a filter is on, "N of M events" with Clear. [events] are
 * the lines the tab has (all of them, not the filtered ones); [players] fill the Player sheet. The filter is only a
 * view: the screen shows `events.filtered(filter)`.
 */
@Composable
internal fun EventsFilterBar(
    events: List<DisplayEvent>,
    filter: EventFilter,
    onFilterChange: (EventFilter) -> Unit,
    players: List<EventsFilterPlayer>,
    dark: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = remember(dark) { FilterPalette(dark) }
    val counts = remember(events, filter.side, filter.playerId) { events.typeCounts(filter) }
    var playerSheet by rememberSaveable { mutableStateOf(false) }
    val groupDescription = if (filter.isActive) stringResource(Res.string.ef_filters_on, filter.activeCount) else stringResource(Res.string.ef_filter_events)
    Column(modifier.fillMaxWidth().drawBehind { drawLine(palette.hairline, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f) }) {
        LazyRow(
            Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = groupDescription },
            contentPadding = PaddingValues(horizontal = ScreenPadding.Horizontal),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "side") { SideChip(filter.side, palette) { onFilterChange(filter.withSide(it)) } }
            item(key = "sep-1") { Separator(palette) }
            // The types that are on come first, so none is scrolled out of sight.
            items(filter.orderedTypes(), key = { it }) { type ->
                TypeChip(type, counts.getValue(type), type in filter.types, palette) { onFilterChange(filter.toggle(type)) }
            }
            item(key = "sep-2") { Separator(palette) }
            item(key = "player") {
                // A player who isn't in the call-up list (stale id) reads as no player.
                val chosen = players.firstOrNull { it.id == filter.playerId }
                MenuChip(
                    label = chosen?.name?.substringBefore(' ') ?: stringResource(Res.string.ef_player),
                    leading = Res.drawable.ic_player,
                    active = chosen != null,
                    palette = palette,
                    description = chosen?.name?.let { stringResource(Res.string.ef_player) + ": " + it },
                    onClick = { playerSheet = true }
                )
            }
        }
        if (filter.isActive) {
            val shown = events.filtered(filter).size
            Row(Modifier.fillMaxWidth().height(40.dp).padding(start = ScreenPadding.Horizontal, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.ef_count_of, shown, events.size),
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    color = palette.secondary,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
                )
                TextButton(onClick = { onFilterChange(filter.cleared()) }, modifier = Modifier.height(40.dp)) {
                    Text(stringResource(Res.string.ef_clear), color = palette.accentText, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
    if (playerSheet) {
        PlayerSheet(
            events = events, players = players, selected = filter.playerId, palette = palette,
            onPick = { id -> onFilterChange(filter.withPlayer(id)); playerSheet = false },
            onDismiss = { playerSheet = false }
        )
    }
}

/** What the list says when the filter lets nothing through: a crossed-out funnel, why, and Clear filters. */
@Composable
internal fun EventsFilterEmpty(onClear: () -> Unit, dark: Boolean, modifier: Modifier = Modifier) {
    val palette = remember(dark) { FilterPalette(dark) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 48.dp, start = 24.dp, end = 24.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(56.dp).background(palette.emptyCircle, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(Res.drawable.ic_ev_filter_off), contentDescription = null, tint = palette.secondary, modifier = Modifier.size(26.dp))
        }
        Text(stringResource(Res.string.ef_empty_title), color = palette.text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        Text(stringResource(Res.string.ef_empty_hint), color = palette.secondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        SecondaryButton(
            text = stringResource(Res.string.ef_clear_all), onClick = onClear, modifier = Modifier.width(220.dp),
            neutral = !dark, color = if (dark) Color.White else null
        )
    }
}

@Composable
private fun Separator(palette: FilterPalette) {
    Box(Modifier.width(1.dp).height(20.dp).background(palette.separator))
}

/** A type's chip: a toggle (checkbox semantics) with its icon (a tick when on) and the count its turning on would show. */
@Composable
private fun TypeChip(type: EventFilterType, count: Int, selected: Boolean, palette: FilterPalette, onClick: () -> Unit) {
    val label = stringResource(type.label())
    val description = stringResource(Res.string.ef_type_cd, label, count)
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = description },
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, maxLines = 1, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium))
                Spacer(Modifier.width(5.dp))
                // A zero stays tappable, only dimmer.
                Text(count.toString(), maxLines = 1,
                    color = chipTextColor(selected, palette).copy(alpha = if (count == 0) 0.40f else 0.75f),
                    style = MaterialTheme.typography.bodyMedium.merge(Tabular).copy(fontSize = 13.sp, fontWeight = FontWeight.Bold))
            }
        },
        leadingIcon = { Icon(painterResource(if (selected) Res.drawable.ic_check else type.icon()), contentDescription = null, modifier = Modifier.size(16.dp)) },
        shape = RoundedCornerShape(8.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            labelColor = palette.text,
            iconColor = palette.text,
            selectedContainerColor = palette.selectedFill,
            selectedLabelColor = palette.selectedText,
            selectedLeadingIconColor = palette.selectedText
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected,
            borderColor = palette.offBorder, selectedBorderColor = palette.selectedBorder,
            borderWidth = 1.dp, selectedBorderWidth = 1.dp
        )
    )
}

private fun chipTextColor(selected: Boolean, palette: FilterPalette): Color = if (selected) palette.selectedText else palette.text

/** The Side chip: its choice, and a menu of Both, Us and Opponent (radio items). Green when it isn't Both. */
@Composable
private fun SideChip(side: FilterSide, palette: FilterPalette, onPick: (FilterSide) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = stringResource(side.label())
    Box {
        MenuChip(
            label = current, leading = null, active = side != FilterSide.BOTH, palette = palette,
            description = stringResource(Res.string.ef_side_cd, current), onClick = { open = true }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = palette.sheet) {
            FilterSide.entries.forEach { option ->
                val on = option == side
                DropdownMenuItem(
                    text = { Text(stringResource(option.label()), color = palette.text, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal) },
                    leadingIcon = { RadioButton(selected = on, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = palette.radio, unselectedColor = palette.outline)) },
                    onClick = { open = false; onPick(option) },
                    modifier = Modifier.semantics { role = Role.RadioButton; selected = on }
                )
            }
        }
    }
}

/** A chip that opens something (the side menu, the player sheet): 32dp high in a 48dp target, a chevron after the label. */
@Composable
private fun MenuChip(
    label: String,
    leading: DrawableResource?,
    active: Boolean,
    palette: FilterPalette,
    description: String?,
    onClick: () -> Unit
) {
    val content = if (active) palette.selectedText else palette.text
    Surface(
        onClick = onClick,
        modifier = Modifier.minimumInteractiveComponentSize().semantics {
            role = Role.DropdownList
            description?.let { contentDescription = it }
        },
        shape = RoundedCornerShape(8.dp),
        color = if (active) palette.selectedFill else Color.Transparent,
        border = BorderStroke(1.dp, if (active) palette.selectedBorder else palette.offBorder)
    ) {
        Row(Modifier.height(32.dp).padding(start = if (leading != null) 8.dp else 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                Icon(painterResource(leading), contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(label, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium))
            Icon(painterResource(Res.drawable.ic_expand_more), contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        }
    }
}

/** The player step: All players, then each of ours with the lines they are in; picking one closes the sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSheet(
    events: List<DisplayEvent>,
    players: List<EventsFilterPlayer>,
    selected: String?,
    palette: FilterPalette,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.sheet,
        contentColor = palette.text
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            Text(stringResource(Res.string.ef_player), color = palette.text, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.heightIn(min = 48.dp).padding(top = 10.dp))
            // Long squads scroll inside the sheet, so it still fits a phone lying down.
            LazyColumn(Modifier.weight(1f, fill = false)) {
                item(key = "all") { PlayerRow(null, stringResource(Res.string.ef_all_players), events.size, selected == null, palette) { onPick(null) } }
                items(players, key = { it.id }) { player ->
                    PlayerRow(player.shirtNumber?.toString() ?: "·", player.name, player.eventCount, selected == player.id, palette) { onPick(player.id) }
                }
            }
        }
    }
}

@Composable
private fun PlayerRow(number: String?, name: String, count: Int, selected: Boolean, palette: FilterPalette, onClick: () -> Unit) {
    val countDescription = pluralStringResource(Res.plurals.ef_player_event_count, count, count)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .drawBehind { drawLine(palette.hairline, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f) }
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$name, $countDescription" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(28.dp).background(palette.badgeFill, CircleShape), contentAlignment = Alignment.Center) {
            Text(number ?: "·", color = palette.badgeText, style = MaterialTheme.typography.labelSmall.merge(Tabular).copy(fontSize = 12.sp, fontWeight = FontWeight.Black))
        }
        Spacer(Modifier.width(12.dp))
        Text(name, modifier = Modifier.weight(1f), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal))
        Text(count.toString(), color = palette.secondary, style = MaterialTheme.typography.bodyMedium.merge(Tabular).copy(fontSize = 13.sp, fontWeight = FontWeight.Medium))
        Spacer(Modifier.width(12.dp))
        RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = palette.radio, unselectedColor = palette.outline))
    }
}

// ---- Previews ----

private fun previewEvents(): List<DisplayEvent> {
    fun e(id: String, type: EventType, minute: Int, player: String? = null, opponent: Boolean = false) = MatchEvent(
        id = id, matchId = "m", type = type, minute = minute, playerId = player, isOpponent = opponent, createdAt = Instant.fromEpochSeconds(1_700_000_000L + minute)
    )
    return buildDisplayEvents(
        listOf(
            e("1", EventType.GOAL, 8, "a"), e("2", EventType.SHOT, 11, opponent = true), e("3", EventType.YELLOW_CARD, 13, "a"),
            e("4", EventType.FOUL, 22, opponent = true), e("5", EventType.CORNER, 29, "b")
        )
    )
}

private val previewPlayers = listOf(EventsFilterPlayer("a", "Rodrigo Silva", 9, 2), EventsFilterPlayer("b", "Afonso Lima", 7, 1))

@Preview
@Composable
private fun EventsFilterBarDarkPreview() {
    SquadcallTheme {
        Column(Modifier.background(DeepCarbon)) {
            EventsFilterBar(previewEvents(), EventFilter(), {}, previewPlayers, dark = true)
            EventsFilterBar(previewEvents(), EventFilter(setOf(EventFilterType.SHOTS, EventFilterType.FOULS), FilterSide.OPPONENT), {}, previewPlayers, dark = true)
            EventsFilterEmpty(onClear = {}, dark = true)
        }
    }
}

@Preview
@Composable
private fun EventsFilterBarLightPreview() {
    SquadcallTheme {
        Column(Modifier.background(Color(0xFFF5F5F5))) {
            EventsFilterBar(previewEvents(), EventFilter(setOf(EventFilterType.CARDS), FilterSide.US, "a"), {}, previewPlayers, dark = false)
            EventsFilterEmpty(onClear = {}, dark = false)
        }
    }
}
