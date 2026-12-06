package com.sportssoftw.squadcall.coach.presentation.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.DeepGreen
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.coach.generated.resources.Res
import squadcall.app.coach.generated.resources.coach_home_create_age_groups
import squadcall.app.coach.generated.resources.coach_home_join
import squadcall.app.coach.generated.resources.home_add
import squadcall.app.coach.generated.resources.home_add_create_sub_new
import squadcall.app.coach.generated.resources.home_add_create_sub_own
import squadcall.app.coach.generated.resources.home_add_import_sub
import squadcall.app.coach.generated.resources.home_add_join_sub
import squadcall.app.coach.generated.resources.ic_import
import squadcall.app.coach.generated.resources.ic_join
import squadcall.app.coach.generated.resources.space_details_import_age_groups
import squadcall.app.shared.generated.resources.ic_add
import squadcall.app.shared.generated.resources.Res as SharedRes

/** What Home's "+" offers. */
enum class AddMenuItem { CREATE, JOIN, IMPORT }

/**
 * The "+" sheet's items: creating age groups (into the coach's own space, or setting it up) and joining with a code
 * always; importing from the clubs app only into a space of their own. Whether the import can run here (the clubs app
 * installed, the server's flag) is the import's own check, on top.
 */
fun addMenuItems(ownSpace: SpaceAgeGroups?): List<AddMenuItem> =
    listOfNotNull(AddMenuItem.CREATE, AddMenuItem.JOIN, AddMenuItem.IMPORT.takeIf { ownSpace != null })

/**
 * Home's "+" sheet, "Adicionar" (design "5 · Menu +"): [items], each closing the sheet before it runs. The scrim, a
 * swipe down or Back close it ([onDismiss]). No wider than 560dp, centred, on a wide window.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeAddSheet(
    items: List<AddMenuItem>,
    hasOwnSpace: Boolean,
    onCreateAgeGroups: () -> Unit,
    onJoinWithCode: () -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 560.dp,
        containerColor = Color.White
    ) {
        HomeAddSheetContent(items, hasOwnSpace, onPick = { item ->
            onDismiss()
            when (item) {
                AddMenuItem.CREATE -> onCreateAgeGroups()
                AddMenuItem.JOIN -> onJoinWithCode()
                AddMenuItem.IMPORT -> onImport()
            }
        })
    }
}

@Composable
private fun HomeAddSheetContent(items: List<AddMenuItem>, hasOwnSpace: Boolean, onPick: (AddMenuItem) -> Unit) {
    // Scrolls when it doesn't fit (a phone lying down).
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        Text(
            stringResource(Res.string.home_add),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = DeepCarbon,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
        )
        items.forEach { item ->
            when (item) {
                AddMenuItem.CREATE -> AddRow(
                    SharedRes.drawable.ic_add,
                    stringResource(Res.string.coach_home_create_age_groups),
                    stringResource(if (hasOwnSpace) Res.string.home_add_create_sub_own else Res.string.home_add_create_sub_new)
                ) { onPick(item) }
                AddMenuItem.JOIN -> AddRow(Res.drawable.ic_join, stringResource(Res.string.coach_home_join), stringResource(Res.string.home_add_join_sub)) { onPick(item) }
                AddMenuItem.IMPORT -> AddRow(
                    Res.drawable.ic_import,
                    stringResource(Res.string.space_details_import_age_groups),
                    stringResource(Res.string.home_add_import_sub)
                ) { onPick(item) }
            }
        }
    }
}

// One of the sheet's choices: its icon in a light green tile, a title and what it does.
@Composable
private fun AddRow(icon: DrawableResource, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(PitchGreen.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = DeepGreen, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = DeepCarbon)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = CarbonGray.copy(alpha = 0.7f))
        }
    }
}

@Preview
@Composable
private fun HomeAddSheetOwnerPreview() {
    SquadcallTheme {
        Box(Modifier.background(Color.White)) {
            HomeAddSheetContent(listOf(AddMenuItem.CREATE, AddMenuItem.JOIN, AddMenuItem.IMPORT), hasOwnSpace = true, onPick = {})
        }
    }
}

@Preview
@Composable
private fun HomeAddSheetNoSpacePreview() {
    SquadcallTheme {
        Box(Modifier.background(Color.White)) {
            HomeAddSheetContent(listOf(AddMenuItem.CREATE, AddMenuItem.JOIN), hasOwnSpace = false, onPick = {})
        }
    }
}
