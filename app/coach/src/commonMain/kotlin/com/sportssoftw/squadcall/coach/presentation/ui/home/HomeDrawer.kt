package com.sportssoftw.squadcall.coach.presentation.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.presentation.ui.components.LocalPlansEnabled
import com.sportssoftw.squadcall.presentation.ui.components.PersonPhoto
import com.sportssoftw.squadcall.presentation.ui.components.displayName
import com.sportssoftw.squadcall.presentation.ui.components.initialsOf
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.DeepGreen
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.coach.generated.resources.Res
import squadcall.app.coach.generated.resources.coach_app_name
import squadcall.app.coach.generated.resources.coach_home_my_space
import squadcall.app.coach.generated.resources.coach_home_title
import squadcall.app.coach.generated.resources.coach_menu_account
import squadcall.app.coach.generated.resources.coach_menu_privacy_options
import squadcall.app.coach.generated.resources.home_menu_create_space
import squadcall.app.coach.generated.resources.home_menu_my_space_sub
import squadcall.app.coach.generated.resources.home_menu_no_space
import squadcall.app.coach.generated.resources.home_menu_sign_out
import squadcall.app.coach.generated.resources.ic_plans
import squadcall.app.coach.generated.resources.plans_title
import squadcall.app.shared.generated.resources.ic_account
import squadcall.app.shared.generated.resources.ic_add
import squadcall.app.shared.generated.resources.ic_age_group
import squadcall.app.shared.generated.resources.ic_home
import squadcall.app.shared.generated.resources.ic_info
import squadcall.app.shared.generated.resources.ic_lock
import squadcall.app.shared.generated.resources.ic_logout
import squadcall.app.shared.generated.resources.Res as SharedRes

/**
 * Home's ☰ side menu (design "6 · Menu lateral"): who's signed in, "My age groups" (this screen), then, once Home has
 * loaded ([spaceKnown]), their own space ("My space", its name and, while plans are on, its plan) or, without one, "No
 * space yet" over "Create my space"; Plans (an owner, plans on), Account, the ads' privacy options where they must be
 * offered ([onPrivacyOptions]), and Sign out. Each item is expected to close the menu.
 */
@Composable
fun HomeDrawer(
    user: HomeUser?,
    ownSpace: SpaceAgeGroups?,
    spaceKnown: Boolean,
    onMyAgeGroups: () -> Unit,
    onOpenMySpace: () -> Unit,
    onCreateSpace: () -> Unit,
    onOpenPlans: () -> Unit,
    onOpenAccount: () -> Unit,
    onPrivacyOptions: (() -> Unit)?,
    onSignOut: () -> Unit
) {
    // Opens from the start edge: its items keep clear of the camera cutout there on a phone lying down too (Material's
    // default only covers the system bars). The header's dark runs up under the status bar, its text below it; the items
    // keep clear of the navigation bar.
    ModalDrawerSheet(
        drawerContainerColor = Color.White,
        modifier = Modifier.widthIn(max = 320.dp),
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
    ) {
        // Scrolls: lying down on a phone the items run past the bottom.
        Column(Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
            DrawerHeader(user)
            Column(Modifier.padding(vertical = 8.dp)) {
                MenuItem(SharedRes.drawable.ic_age_group, stringResource(Res.string.coach_home_title), onMyAgeGroups, selected = true)
                if (spaceKnown) {
                    if (ownSpace != null) {
                        val plan = if (LocalPlansEnabled.current) ownSpace.plan.displayName() else null
                        MenuItem(
                            SharedRes.drawable.ic_home,
                            stringResource(Res.string.coach_home_my_space),
                            onOpenMySpace,
                            subtitle = plan?.let { stringResource(Res.string.home_menu_my_space_sub, ownSpace.space.name, it) } ?: ownSpace.space.name
                        )
                    } else {
                        NoSpaceYet()
                        MenuItem(SharedRes.drawable.ic_add, stringResource(Res.string.home_menu_create_space), onCreateSpace, accent = true)
                    }
                }
                MenuDivider()
                // Only once they own a space, and while plans are on: its plan.
                if (LocalPlansEnabled.current && ownSpace != null) {
                    MenuItem(Res.drawable.ic_plans, stringResource(Res.string.plans_title), onOpenPlans)
                }
                MenuItem(SharedRes.drawable.ic_account, stringResource(Res.string.coach_menu_account), onOpenAccount)
                onPrivacyOptions?.let { MenuItem(SharedRes.drawable.ic_lock, stringResource(Res.string.coach_menu_privacy_options), it) }
                MenuDivider()
                MenuItem(SharedRes.drawable.ic_logout, stringResource(Res.string.home_menu_sign_out), onSignOut)
            }
        }
    }
}

// The signed-in coach: their initials, name and email on the dark header; the app's name when they couldn't be read.
@Composable
private fun DrawerHeader(user: HomeUser?) {
    Row(
        Modifier.fillMaxWidth().background(DeepCarbon).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (user == null) {
            Text(stringResource(Res.string.coach_app_name), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
            return@Row
        }
        PersonPhoto(photoUrl = null, initials = user.initials, size = 48.dp, background = PitchGreen, initialsColor = Color.White)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(user.fullName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(user.email, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The initials on the menu's header: the first letters of the first and last of the full name's words. */
private val HomeUser.initials: String
    get() = fullName.split(' ').filter { it.isNotBlank() }.let { words ->
        initialsOf(words.firstOrNull() ?: firstName, if (words.size > 1) words.last() else "")
    }

@Composable
private fun NoSpaceYet() {
    Row(
        Modifier.padding(start = 28.dp, end = 28.dp, top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(painterResource(SharedRes.drawable.ic_info), contentDescription = null, tint = CarbonGray.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
        Text(stringResource(Res.string.home_menu_no_space), style = MaterialTheme.typography.bodySmall, color = CarbonGray.copy(alpha = 0.7f))
    }
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 6.dp), color = CarbonGray.copy(alpha = 0.1f))
}

// One line of the menu; [selected] is the screen it's on, [accent] a line that creates something (green).
@Composable
private fun MenuItem(
    icon: DrawableResource,
    label: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    accent: Boolean = false,
    subtitle: String? = null
) {
    val color = if (selected || accent) DeepGreen else DeepCarbon
    NavigationDrawerItem(
        icon = { Icon(painterResource(icon), contentDescription = null, tint = color) },
        label = {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(label, color = color, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = CarbonGray.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        selected = selected,
        onClick = onClick,
        colors = NavigationDrawerItemDefaults.colors(selectedContainerColor = PitchGreen.copy(alpha = 0.12f), unselectedContainerColor = Color.Transparent),
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
    )
}
