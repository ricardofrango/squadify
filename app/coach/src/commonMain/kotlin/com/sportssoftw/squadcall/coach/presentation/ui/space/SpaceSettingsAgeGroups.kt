package com.sportssoftw.squadcall.coach.presentation.ui.space

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.SpaceAgeGroup
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.theme.AmberText
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.theme.SectionBorderColor
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.coach.generated.resources.Res
import squadcall.app.coach.generated.resources.home_locked
import squadcall.app.coach.generated.resources.space_details_born
import squadcall.app.coach.generated.resources.space_details_empty_title
import squadcall.app.coach.generated.resources.space_settings_age_groups
import squadcall.app.coach.generated.resources.space_settings_import
import squadcall.app.shared.generated.resources.btn_edit
import squadcall.app.shared.generated.resources.cd_more_options
import squadcall.app.shared.generated.resources.ic_more
import squadcall.app.shared.generated.resources.Res as SharedRes

/**
 * "Escalões deste espaço" in "O meu espaço" › Definições: one row per age group (crest, name, birth years), in the
 * order [ageGroups] has ([settingsAgeGroups]). A tap opens the age group ([onOpenAgeGroup]); one the plan locks
 * opens Plans instead ([onSeePlans]), as on Home. ⋮ › Editar opens its edit screen, where it can also be deleted.
 * Under them, "Importar da app de clubes" when [onImport] is given (the clubs app is there and the import is on).
 */
@Composable
fun SpaceSettingsAgeGroups(
    ageGroups: List<SpaceAgeGroup>,
    onOpenAgeGroup: (ageGroupId: String) -> Unit,
    onEditAgeGroup: (ageGroupId: String) -> Unit,
    onSeePlans: () -> Unit,
    onImport: (() -> Unit)?
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(Res.string.space_settings_age_groups),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = CarbonGray,
            modifier = Modifier.padding(start = 4.dp)
        )
        SectionCard(contentPadding = PaddingValues(0.dp)) {
            if (ageGroups.isEmpty()) {
                Text(
                    stringResource(Res.string.space_details_empty_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CarbonGray.copy(alpha = 0.75f),
                    modifier = Modifier.padding(16.dp)
                )
            }
            ageGroups.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = SectionBorderColor)
                AgeGroupRow(
                    row,
                    onClick = { if (row.locked) onSeePlans() else onOpenAgeGroup(row.ageGroup.id) },
                    onEdit = { onEditAgeGroup(row.ageGroup.id) }
                )
            }
            if (onImport != null) {
                HorizontalDivider(color = SectionBorderColor)
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onImport).heightIn(min = 48.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(Res.string.space_settings_import),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = PitchGreen,
                        modifier = Modifier.weight(1f)
                    )
                    Text("›", style = MaterialTheme.typography.titleLarge, color = CarbonGray.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun AgeGroupRow(row: SpaceAgeGroup, onClick: () -> Unit, onEdit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f).alpha(if (row.locked) 0.6f else 1f), verticalAlignment = Alignment.CenterVertically) {
            AgeGroupCrest(row.ageGroup, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    row.ageGroup.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = DeepCarbon,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.space_details_born, bornYears(row.ageGroup)), style = MaterialTheme.typography.bodySmall, color = CarbonGray.copy(alpha = 0.7f))
                    if (row.locked) {
                        Text(stringResource(Res.string.home_locked), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = AmberText)
                    }
                }
            }
        }
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(painterResource(SharedRes.drawable.ic_more), stringResource(SharedRes.string.cd_more_options), tint = CarbonGray)
            }
            DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.background(Color.White)) {
                DropdownMenuItem(
                    text = { Text(stringResource(SharedRes.string.btn_edit), color = DeepCarbon) },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    }
                )
            }
        }
    }
}

private fun previewRow(id: String, name: String, year: Int, locked: Boolean = false) = SpaceAgeGroup(
    AgeGroup(id = id, clubId = "space-1", name = name, seasonId = "s1", startYear = year, endYear = year, teamSize = 7),
    teams = listOf("A"),
    locked = locked
)

@Preview
@Composable
private fun SpaceSettingsAgeGroupsPreview() {
    SquadcallTheme {
        Box(Modifier.background(ScreenBackground).padding(16.dp)) {
            SpaceSettingsAgeGroups(
                listOf(
                    previewRow("1", "CF Santa Iria - Sub 9", 2018),
                    previewRow("2", "Povoense - Sub 12", 2015),
                    previewRow("3", "Povoense - Sub 13", 2014, locked = true)
                ),
                onOpenAgeGroup = {}, onEditAgeGroup = {}, onSeePlans = {}, onImport = {}
            )
        }
    }
}

@Preview
@Composable
private fun SpaceSettingsNoAgeGroupsPreview() {
    SquadcallTheme {
        Box(Modifier.background(ScreenBackground).padding(16.dp)) {
            SpaceSettingsAgeGroups(emptyList(), onOpenAgeGroup = {}, onEditAgeGroup = {}, onSeePlans = {}, onImport = null)
        }
    }
}
