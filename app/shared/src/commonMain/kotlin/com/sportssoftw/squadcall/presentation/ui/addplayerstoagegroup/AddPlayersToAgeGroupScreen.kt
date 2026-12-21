package com.sportssoftw.squadcall.presentation.ui.addplayerstoagegroup

import com.sportssoftw.squadcall.presentation.ui.components.AdOverBar
import androidx.compose.foundation.lazy.LazyListScope
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.navigation.collectSettledState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import com.sportssoftw.squadcall.presentation.ui.components.LoadMoreEffect
import com.sportssoftw.squadcall.presentation.ui.components.loadingMoreItem
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.PlayerPosition
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.SeasonType
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.PinnedBottomBar
import com.sportssoftw.squadcall.presentation.ui.components.readableWidth
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryLoadingButton
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import com.sportssoftw.squadcall.presentation.ui.components.labelRes
import com.sportssoftw.squadcall.presentation.ui.components.PlayerBadge
import squadcall.app.shared.generated.resources.*
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private val FormRoundedShape = RoundedCornerShape(18.dp)

/**
 * Adds club players to an age-group pool. Built to the "Add players to age group" artboard of the
 * design canvas linked in AI_GUIDELINES.md ("UI Design Reference"), consistent with the Create
 * Teams / Create Age Groups screens: an age-group picker (defaults to the age group in the most
 * recently-ending season), a search box, and a scrollable list of **eligible** players -- club
 * players old enough for the group who aren't in it yet, a page at a time and searched on the server
 * (the next page loads as the list scrolls). Tapping a row toggles it; a sticky CREATE adds the
 * whole selection in one request.
 */
@Composable
fun AddPlayersToAgeGroupScreen(
    clubId: String,
    clubName: String,
    initialAgeGroupId: String? = null,
    onNavigateBack: () -> Unit,
    onNavigateToCreatePlayers: (ageGroupId: String?) -> Unit,
    onPlayersAdded: () -> Unit,
    // True once, on return from the create-players screen -- reload the eligible list so the
    // just-registered players are pickable straight away.
    refreshOnReturn: Boolean = false,
    viewModel: AddPlayersToAgeGroupViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val uiState = viewModel.state.collectSettledState()
        LaunchedEffect(clubId) {
            viewModel.load(clubId, initialAgeGroupId)
        }

        LaunchedEffect(refreshOnReturn) {
            if (refreshOnReturn) viewModel.refreshEligiblePlayers()
        }

        LaunchedEffect(viewModel.navigationEvent) {
            viewModel.navigationEvent.collect { event ->
                when (event) {
                    AddPlayersToAgeGroupNavigationEvent.NavigateBackWithPlayersAdded -> onPlayersAdded()
                }
            }
        }

        AddPlayersToAgeGroupContent(
            uiState = uiState,
            onNavigateBack = onNavigateBack,
            onSearchChange = viewModel::onSearchChanged,
            onAgeGroupSelected = viewModel::onAgeGroupSelected,
            onLoadMore = viewModel::loadMore,
            onPlayerToggled = viewModel::onPlayerToggled,
            onAddNewPlayer = { onNavigateToCreatePlayers((uiState as? AddPlayersToAgeGroupUiState.Idle)?.selectedAgeGroup?.id) },
            onAddClick = viewModel::onAddClicked
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPlayersToAgeGroupContent(
    uiState: AddPlayersToAgeGroupUiState,
    onNavigateBack: () -> Unit,
    onSearchChange: (String) -> Unit,
    onAgeGroupSelected: (String) -> Unit,
    onLoadMore: () -> Unit,
    onPlayerToggled: (String) -> Unit,
    onAddNewPlayer: () -> Unit,
    onAddClick: () -> Unit
) {
    val idle = uiState as? AddPlayersToAgeGroupUiState.Idle
    val selectedAgeGroup = idle?.selectedAgeGroup
    val subtitle = selectedAgeGroup?.let { ag ->
        val season = idle.seasonNameFor(ag)
        if (season != null) "${ag.name} · $season" else ag.name
    }

    Scaffold(
        contentWindowInsets = ScreenWindowInsets,
        containerColor = ScreenBackground,
        topBar = {
            SquadcallTopBar(
                title = stringResource(Res.string.title_add_players_to_age_group),
                subtitle = subtitle,
                onNavigateBack = onNavigateBack
            )
        },
        bottomBar = {
            // Pinned, as on every form: the list scrolls under it. The ad above it.
            AdOverBar(if (idle == null || idle.ageGroups.isEmpty()) null else ({
                val selectedCount = idle.selectedPlayerIds.size
                PinnedBottomBar {
                    idle.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    PrimaryLoadingButton(
                        text = if (selectedCount == 1) stringResource(Res.string.btn_add_player_one) else stringResource(Res.string.btn_add_players_other, selectedCount),
                        submittingText = stringResource(Res.string.btn_adding_players),
                        isLoading = idle.isSubmitting,
                        enabled = selectedCount > 0,
                        onClick = onAddClick
                    )
                }
            }))
        }
    ) { paddingValues ->
        when (uiState) {
            is AddPlayersToAgeGroupUiState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(paddingValues).background(ScreenBackground),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = PitchGreen)
                }
            }

            is AddPlayersToAgeGroupUiState.Idle -> if (uiState.ageGroups.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(paddingValues).background(ScreenBackground).screenContentPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(Res.string.msg_no_age_groups_for_add_players),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DeepCarbon.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val searchQuery = uiState.query
                val selectedCount = uiState.selectedPlayerIds.size

                // The age group, the search and "Add a new player": above the list, unless the screen is
                // short (a phone lying down: under 480dp there was no room left and the list didn't show
                // at all). There they're the list's first rows and scroll away with it.
                BoxWithConstraints(Modifier.fillMaxSize().padding(paddingValues).background(ScreenBackground)) {
                val header = @Composable {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AgeGroupPicker(
                                label = stringResource(Res.string.label_age_group_field),
                                selectedText = selectedAgeGroup?.let { ag ->
                                    idle?.seasonNameFor(ag)?.let { "${ag.name} · $it" } ?: ag.name
                                },
                                options = uiState.ageGroups.map { ag ->
                                    ag.id to (uiState.seasonNameFor(ag)?.let { "${ag.name} · $it" } ?: ag.name)
                                },
                                onOptionSelected = onAgeGroupSelected
                            )

                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = onSearchChange,
                                label = { Text(stringResource(Res.string.label_search_players)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = FormRoundedShape,
                                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, disabledContainerColor = Color.White, 
                                    focusedTextColor = DeepCarbon,
                                    unfocusedTextColor = DeepCarbon,
                                    focusedBorderColor = PitchGreen,
                                    unfocusedBorderColor = CarbonGray.copy(alpha = 0.3f),
                                    focusedLabelColor = PitchGreen,
                                    unfocusedLabelColor = CarbonGray
                                )
                            )

                            OutlinedButton(
                                onClick = onAddNewPlayer,
                                modifier = Modifier.fillMaxWidth(),
                                shape = FormRoundedShape,
                                border = BorderStroke(1.dp, PitchGreen.copy(alpha = 0.4f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PitchGreen)
                            ) {
                                Text("+ ${stringResource(Res.string.btn_add_new_player)}")
                            }

                            if (selectedCount > 0) {
                                Text(
                                    text = stringResource(Res.string.label_players_selected, selectedCount),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DeepCarbon.copy(alpha = 0.6f)
                                )
                            }
                    }
                }
                val listState = rememberLazyListState()
                LoadMoreEffect(listState, enabled = uiState.hasMore && !uiState.loadingMore, onLoadMore = onLoadMore)
                val playerRows: LazyListScope.() -> Unit = {
                    items(uiState.eligiblePlayers, key = { it.id }) { player ->
                        PlayerRow(
                            player = player,
                            selected = player.id in uiState.selectedPlayerIds,
                            playsUp = selectedAgeGroup != null &&
                                player.birthDate.year > selectedAgeGroup.endYear,
                            onClick = { onPlayerToggled(player.id) }
                        )
                    }
                    loadingMoreItem(uiState.loadingMore)
                }
                val screen = Modifier
                    .fillMaxSize()
                    // No wider than a form, centred, on a wide screen.
                    .readableWidth()
                    .padding(horizontal = ScreenPadding.Horizontal)
                if (maxHeight < 480.dp) {
                    LazyColumn(
                        modifier = screen,
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(top = 16.dp, bottom = 12.dp)
                    ) {
                        item { Box(Modifier.padding(bottom = 4.dp)) { header() } }
                        when {
                            uiState.loadingEligible -> item {
                                Box(Modifier.fillParentMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = PitchGreen)
                                }
                            }
                            uiState.eligiblePlayers.isEmpty() -> item {
                                EligibleEmptyState(hasSearch = uiState.anyEligible && searchQuery.isNotBlank())
                            }
                            else -> playerRows()
                        }
                    }
                } else {
                    Column(
                        modifier = screen.padding(top = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        header()
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when {
                                uiState.loadingEligible ->
                                    CircularProgressIndicator(
                                        color = PitchGreen,
                                        modifier = Modifier.align(Alignment.Center)
                                    )

                                uiState.eligiblePlayers.isEmpty() ->
                                    EligibleEmptyState(hasSearch = uiState.anyEligible && searchQuery.isNotBlank())

                                else -> LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    state = listState,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                                    content = playerRows
                                )
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun AgeGroupPicker(
    label: String,
    selectedText: String?,
    options: List<Pair<String, String>>,
    onOptionSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = DeepCarbon.copy(alpha = 0.5f)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box {
            Surface(
                onClick = { if (options.isNotEmpty()) expanded = true },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = FormRoundedShape,
                color = Color.White,
                border = BorderStroke(1.dp, CarbonGray.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = selectedText ?: stringResource(Res.string.label_choose_age_group),
                        color = if (selectedText != null) DeepCarbon else DeepCarbon.copy(alpha = 0.4f),
                        fontWeight = if (selectedText != null) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("▾", color = DeepCarbon.copy(alpha = 0.4f), fontWeight = FontWeight.Bold)
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(Color.White)
            ) {
                options.forEach { (value, name) ->
                    DropdownMenuItem(
                        text = { Text(name, color = DeepCarbon) },
                        onClick = {
                            onOptionSelected(value)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerRow(
    player: Player,
    selected: Boolean,
    playsUp: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = FormRoundedShape,
        color = if (selected) PitchGreen.copy(alpha = 0.08f) else Color.White,
        border = BorderStroke(1.dp, if (selected) PitchGreen else CarbonGray.copy(alpha = 0.15f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerBadge(player.photoUrl, player.shirtNumber, photoSize = 40.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${player.firstName} ${player.lastName}",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = DeepCarbon,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = listOfNotNull(
                            player.birthDate.year.toString(),
                            player.position?.let { stringResource(it.labelRes()) }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = DeepCarbon.copy(alpha = 0.55f)
                    )
                    if (playsUp) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = PitchGreen.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = stringResource(Res.string.label_plays_up),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = PitchGreen
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            if (selected) {
                Box(
                    modifier = Modifier.size(24.dp).background(PitchGreen, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                }
            } else {
                Box(
                    modifier = Modifier.size(24.dp)
                        .border(1.dp, CarbonGray.copy(alpha = 0.4f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun EligibleEmptyState(hasSearch: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_player),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = DeepCarbon.copy(alpha = 0.3f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(
                if (hasSearch) Res.string.msg_no_players_match_search
                else Res.string.msg_no_eligible_players_title
            ),
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
            color = DeepCarbon,
            textAlign = TextAlign.Center
        )
        if (!hasSearch) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(Res.string.msg_no_eligible_players_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = DeepCarbon.copy(alpha = 0.6f),
                textAlign = TextAlign.Center
            )
        }
    }
}

// ---- Previews ----

private fun previewSeason(id: String, name: String) = Season(
    id = id, clubId = "c1", name = name, type = SeasonType.EUROPEAN_YEAR,
    startDate = LocalDate(2026, 7, 1), endDate = LocalDate(2027, 6, 30), active = true
)

private fun previewAgeGroup(id: String, name: String, seasonId: String, birthYear: Int) = AgeGroup(
    id = id, clubId = "c1", name = name, seasonId = seasonId, startYear = birthYear, endYear = birthYear
)

private fun previewPlayer(id: String, first: String, last: String, birthYear: Int, position: PlayerPosition? = null) = Player(
    id = id, clubId = "c1", firstName = first, lastName = last,
    birthDate = LocalDate(birthYear, 3, 14), shirtNumber = null, photoUrl = null, active = true, position = position
)

@Preview
@Composable
private fun AddPlayersToAgeGroupContentPreview() {
    SquadcallTheme {
        AddPlayersToAgeGroupContent(
            uiState = AddPlayersToAgeGroupUiState.Idle(
                ageGroups = listOf(previewAgeGroup("a1", "Sub 2015", "s1", 2015)),
                seasons = listOf(previewSeason("s1", "26/27")),
                selectedAgeGroupId = "a1",
                eligiblePlayers = listOf(
                    previewPlayer("p1", "Afonso", "Rebelo", 2015, PlayerPosition.GOALKEEPER),
                    previewPlayer("p2", "Bruno", "Costa", 2016, PlayerPosition.WINGER),
                    previewPlayer("p3", "Carlos", "Dias", 2015)
                ),
                selectedPlayerIds = setOf("p1")
            ),
            onNavigateBack = {},
            onSearchChange = {},
            onAgeGroupSelected = {},
            onLoadMore = {},
            onPlayerToggled = {},
            onAddNewPlayer = {},
            onAddClick = {}
        )
    }
}

@Preview
@Composable
private fun AddPlayersToAgeGroupEmptyPreview() {
    SquadcallTheme(darkTheme = true) {
        AddPlayersToAgeGroupContent(
            uiState = AddPlayersToAgeGroupUiState.Idle(
                ageGroups = listOf(previewAgeGroup("a1", "Sub 2015", "s1", 2015)),
                seasons = listOf(previewSeason("s1", "26/27")),
                selectedAgeGroupId = "a1",
                eligiblePlayers = emptyList()
            ),
            onNavigateBack = {},
            onSearchChange = {},
            onAgeGroupSelected = {},
            onLoadMore = {},
            onPlayerToggled = {},
            onAddNewPlayer = {},
            onAddClick = {}
        )
    }
}

@Preview(widthDp = 780, heightDp = 360)
@Composable
private fun AddPlayersToAgeGroupLandscapePreview() {
    SquadcallTheme {
        AddPlayersToAgeGroupContent(
            uiState = AddPlayersToAgeGroupUiState.Idle(
                ageGroups = listOf(previewAgeGroup("a1", "Sub 2015", "s1", 2015)),
                seasons = listOf(previewSeason("s1", "26/27")),
                selectedAgeGroupId = "a1",
                eligiblePlayers = listOf(previewPlayer("p1", "Afonso", "Rebelo", 2016)),
                selectedPlayerIds = setOf("p1"),
                isSubmitting = true
            ),
            onNavigateBack = {},
            onSearchChange = {},
            onAgeGroupSelected = {},
            onLoadMore = {},
            onPlayerToggled = {},
            onAddNewPlayer = {},
            onAddClick = {}
        )
    }
}
