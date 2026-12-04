package com.sportssoftw.squadcall.coach.presentation.ui.space

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sportssoftw.squadcall.coach.domain.CheckAgeGroupRoomUseCase
import com.sportssoftw.squadcall.data.remote.isNotInPlan
import com.sportssoftw.squadcall.domain.config.FeatureFlagsStore
import com.sportssoftw.squadcall.model.SpacePlan
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.agegroupimport.AgeGroupHandoff
import com.sportssoftw.squadcall.presentation.agegroupimport.AgeGroupHandoffLauncher
import com.sportssoftw.squadcall.presentation.agegroupimport.AgeGroupImportDialog
import com.sportssoftw.squadcall.presentation.agegroupimport.CLUBS_APP_PACKAGES
import com.sportssoftw.squadcall.presentation.agegroupimport.rememberAgeGroupHandoff
import com.sportssoftw.squadcall.presentation.ui.components.AgeGroupsNotInPlanDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import squadcall.app.coach.generated.resources.Res
import squadcall.app.coach.generated.resources.space_details_import_failed
import squadcall.app.coach.generated.resources.space_details_import_training_skipped
import squadcall.app.shared.generated.resources.import_still_running
import squadcall.app.shared.generated.resources.Res as SharedRes

/**
 * Copying an age group from the clubs app into a space (TECHNICAL_DECISIONS §81), wherever the coach app offers it (the
 * space's details, Home's "+"). [available] only when the server's feature flag is on and the clubs app is installed.
 * [start] first asks the coach server for room (its plan decides, not the app): a refusal opens the plan popup; anything
 * else goes on to the clubs app, and the server refuses again if the room has gone by the time the copy is made. The
 * dialogs are [AgeGroupImportDialogs], what came of each import [AgeGroupImportMessages].
 */
@Stable
class AgeGroupImport internal constructor(
    val available: Boolean,
    private val state: AgeGroupImportState,
    private val launcher: AgeGroupHandoffLauncher,
    private val scope: CoroutineScope,
    private val checkAgeGroupRoom: CheckAgeGroupRoomUseCase
) {
    /** Imports into [spaceId]: room first, then the clubs app's consent, then the import dialog. */
    fun start(spaceId: String) = askRoom(spaceId, launcher::start)

    /**
     * Asks the coach server for room for one more age group in [spaceId], then does [then] (the import, or the age group
     * wizard); a refusal opens the plan popup instead.
     */
    fun askRoom(spaceId: String, then: () -> Unit) {
        scope.launch {
            try {
                checkAgeGroupRoom(spaceId)
                then()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e.isNotInPlan) state.planRefused = true else then()
            }
        }
    }

    internal val handoff: AgeGroupHandoff? get() = state.handoff
    internal val planRefused: Boolean get() = state.planRefused
    internal val importedWithoutTraining: Int get() = state.importedWithoutTraining
    internal val failures: Int get() = state.failures
    internal val stillRunning: Boolean get() = state.stillRunning
    internal fun closeDialog() { state.handoff = null }
    internal fun closePlanPopup() { state.planRefused = false }
    internal fun imported(trainingSkipped: Boolean) {
        state.handoff = null
        if (trainingSkipped) state.importedWithoutTraining++
    }
    internal fun failed(stillRunning: Boolean) {
        state.handoff = null
        state.stillRunning = stillRunning
        state.failures++
    }
}

// What lasts between compositions: the clubs app's grant while its dialog is open, the plan popup, and the counters.
internal class AgeGroupImportState {
    var handoff by mutableStateOf<AgeGroupHandoff?>(null)
    var planRefused by mutableStateOf(false)
    // The imports that left out their training (the space's plan has none): counted, so each shows once.
    var importedWithoutTraining by mutableIntStateOf(0)
    // The imports that failed: the dialog closes on a failure (its grant is used up), so the failure is said in a snackbar.
    var failures by mutableIntStateOf(0)
    // The last one wasn't a failure: no answer in time, the server goes on with the copy (TECHNICAL_DECISIONS §81).
    var stillRunning by mutableStateOf(false)
}

@Composable
fun rememberAgeGroupImport(): AgeGroupImport {
    val state = remember { AgeGroupImportState() }
    val launcher = rememberAgeGroupHandoff(CLUBS_APP_PACKAGES) { state.handoff = it }
    val featureFlags by koinInject<FeatureFlagsStore>().flags.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val checkAgeGroupRoom = koinInject<CheckAgeGroupRoomUseCase>()
    val available = launcher.installed && featureFlags.ageGroupImport
    return remember(available, launcher, scope, checkAgeGroupRoom) { AgeGroupImport(available, state, launcher, scope, checkAgeGroupRoom) }
}

/**
 * The import dialog into [spaceId] while the clubs app's grant is in, and the plan popup after a refusal of room.
 * [sport] is the space's, [plan] its owner's ([AgeGroupImportDialog]'s `ownPlan`); [onImported] after a copy (reload).
 */
@Composable
fun AgeGroupImportDialogs(import: AgeGroupImport, spaceId: String, sport: SportType, plan: SpacePlan?, onImported: () -> Unit) {
    import.handoff?.let { handoff ->
        AgeGroupImportDialog(
            clubId = spaceId,
            clubSport = sport,
            ownPlan = plan,
            handoff = handoff,
            onImported = { result ->
                import.imported(result.trainingSkipped)
                onImported()
            },
            onFailed = { import.failed(stillRunning = false) },
            onStillRunning = { import.failed(stillRunning = true) },
            onDismiss = import::closeDialog
        )
    }
    if (import.planRefused) {
        plan?.let { AgeGroupsNotInPlanDialog(it, onDismiss = import::closePlanPopup) }
    }
}

/** What an import left to say, in [snackbar]: imported without its training, failed, or still running on the server. */
@Composable
fun AgeGroupImportMessages(import: AgeGroupImport, snackbar: SnackbarHostState) {
    val trainingSkipped = stringResource(Res.string.space_details_import_training_skipped)
    val failed = if (import.stillRunning) stringResource(SharedRes.string.import_still_running) else stringResource(Res.string.space_details_import_failed)
    LaunchedEffect(import.importedWithoutTraining) {
        if (import.importedWithoutTraining > 0) snackbar.showSnackbar(trainingSkipped, duration = SnackbarDuration.Long)
    }
    LaunchedEffect(import.failures) {
        if (import.failures > 0) snackbar.showSnackbar(failed, duration = SnackbarDuration.Long)
    }
}
