package com.sportssoftw.squadcall.presentation.ui.editagegroup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.config.AppFeatures
import com.sportssoftw.squadcall.domain.usecase.DeleteAgeGroupLogoUseCase
import com.sportssoftw.squadcall.domain.usecase.DeleteAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupsUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdateAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.UploadAgeGroupLogoUseCase
import com.sportssoftw.squadcall.model.UpdateAgeGroupRequest
import com.sportssoftw.squadcall.model.ageGroupClubName
import com.sportssoftw.squadcall.presentation.errorMessage
import com.sportssoftw.squadcall.presentation.ui.components.LogoDraft
import com.sportssoftw.squadcall.presentation.ui.components.MAX_LOGO_BYTES
import org.jetbrains.compose.resources.getString
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.edit_age_group_crest_failed
import squadcall.app.shared.generated.resources.edit_age_group_delete_failed
import squadcall.app.shared.generated.resources.edit_age_group_failed
import squadcall.app.shared.generated.resources.edit_age_group_load_failed
import squadcall.app.shared.generated.resources.msg_logo_too_big

/** The editable fields. A single-year group has [startYear] == [endYear]. */
data class AgeGroupFormFields(
    val name: String,
    val twoYears: Boolean,
    val startYear: Int,
    val endYear: Int,
    val teamSize: Int?
)

sealed class EditAgeGroupUiState {
    data object Loading : EditAgeGroupUiState()
    data class Error(val message: String) : EditAgeGroupUiState()

    data class Idle(
        val seasonName: String,
        val teamSizeOptions: List<Int>,
        // Birth years taken by the season's other age groups -- left out of the pickers, so a
        // duplicate span can't be picked (the server rejects one too).
        val usedByOthers: Set<Int>,
        // Birth years of the players in the pool: the new oldest year can't shut any of them out.
        val poolBirthYears: List<Int>,
        val original: AgeGroupFormFields,
        val form: AgeGroupFormFields,
        val isSubmitting: Boolean = false,
        val submitError: String? = null,
        // Delete age group (the server's gate): how many teams and players it has, for the confirm, and
        // whether its lone players go too (the coach app).
        val canDelete: Boolean = false,
        val teamCount: Int = 0,
        val playerCount: Int = 0,
        val deletesPlayers: Boolean = false,
        val isDeleting: Boolean = false,
        // The crest (the coach app, §57): shown and saved with the form; [crestSaveFailed] after the fields
        // saved but the crest didn't, so Save tries the crest again.
        val showsCrest: Boolean = false,
        val crest: LogoDraft = LogoDraft(),
        val crestSaveFailed: Boolean = false,
        // The fields were saved on this screen (a crest then failed, keeping it open): leaving must reload
        // what's behind, which shows the name and years.
        val fieldsSaved: Boolean = false
    ) : EditAgeGroupUiState() {
        val inverted: Boolean get() = form.twoYears && form.startYear < form.endYear

        /** The span shares a birth year with another age group of the season (e.g. after switching to two years). */
        val collides: Boolean get() = (form.endYear..form.startYear).any { it in usedByOthers }

        /** Players the new span would leave ineligible (born before the new oldest year). */
        val shutOut: Int get() = poolBirthYears.count { it < form.endYear }

        /** The fields differ from the saved ones (the crest aside). */
        val fieldsChanged: Boolean get() = form.copy(name = form.name.trim()) != original

        val isDirty: Boolean get() = fieldsChanged || crest.changed
        val canSave: Boolean get() = isDirty && form.name.isNotBlank() && !inverted && !collides && shutOut == 0 && !isSubmitting

        fun toRequest(): UpdateAgeGroupRequest {
            val spanChanged = form.startYear != original.startYear || form.endYear != original.endYear
            return UpdateAgeGroupRequest(
                name = form.name.trim().takeIf { it != original.name },
                startYear = form.startYear.takeIf { spanChanged },
                endYear = form.endYear.takeIf { spanChanged },
                teamSize = form.teamSize.takeIf { it != original.teamSize }
            )
        }
    }
}

class EditAgeGroupViewModel(
    private val getAgeGroupDetailsUseCase: GetAgeGroupDetailsUseCase,
    private val getAgeGroupsUseCase: GetAgeGroupsUseCase,
    private val updateAgeGroupUseCase: UpdateAgeGroupUseCase,
    private val deleteAgeGroupUseCase: DeleteAgeGroupUseCase,
    private val uploadAgeGroupLogoUseCase: UploadAgeGroupLogoUseCase,
    private val deleteAgeGroupLogoUseCase: DeleteAgeGroupLogoUseCase,
    private val appFeatures: AppFeatures
) : ViewModel() {

    private val _state = MutableStateFlow<EditAgeGroupUiState>(EditAgeGroupUiState.Loading)
    val state: StateFlow<EditAgeGroupUiState> = _state.asStateFlow()

    private val _saved = MutableSharedFlow<Unit>()
    val saved: SharedFlow<Unit> = _saved.asSharedFlow()

    private val _deleted = MutableSharedFlow<Unit>()
    val deleted: SharedFlow<Unit> = _deleted.asSharedFlow()

    fun load(ageGroupId: String) {
        viewModelScope.launch {
            _state.value = EditAgeGroupUiState.Loading
            _state.value = try {
                val details = getAgeGroupDetailsUseCase(ageGroupId)
                val ag = details.ageGroup
                // The coach app's spaces: only the same club's age groups take its years (the server's rule too).
                val sameClub = ageGroupClubName(ag.name)?.lowercase()
                val others = getAgeGroupsUseCase(ag.clubId).filter {
                    it.seasonId == ag.seasonId && it.id != ag.id && (!appFeatures.spaces || ageGroupClubName(it.name)?.lowercase() == sameClub)
                }
                val fields = AgeGroupFormFields(ag.name, ag.startYear != ag.endYear, ag.startYear, ag.endYear, ag.teamSize)
                EditAgeGroupUiState.Idle(
                    seasonName = details.season.name,
                    teamSizeOptions = details.club.sport.teamSizes,
                    usedByOthers = others.flatMap { it.endYear..it.startYear }.toSet(),
                    poolBirthYears = details.players.map { it.birthDate.year },
                    original = fields,
                    form = fields,
                    canDelete = details.canDeleteAgeGroup,
                    teamCount = details.teams.size,
                    playerCount = details.players.size,
                    deletesPlayers = appFeatures.spaces,
                    showsCrest = appFeatures.spaces && appFeatures.photos,
                    crest = LogoDraft(ag.logoUrl)
                )
            } catch (e: Exception) {
                EditAgeGroupUiState.Error(errorMessage(e, Res.string.edit_age_group_load_failed))
            }
        }
    }

    fun updateForm(transform: (AgeGroupFormFields) -> AgeGroupFormFields) {
        _state.update { (it as? EditAgeGroupUiState.Idle)?.copy(form = transform(it.form), submitError = null) ?: it }
    }

    /** A picked crest, shown straight away and uploaded on save. Too big for the server, it's refused here. */
    fun onCrestPicked(bytes: ByteArray) {
        if (bytes.size > MAX_LOGO_BYTES) {
            viewModelScope.launch {
                val message = getString(Res.string.msg_logo_too_big)
                _state.update { (it as? EditAgeGroupUiState.Idle)?.copy(submitError = message) ?: it }
            }
            return
        }
        _state.update { (it as? EditAgeGroupUiState.Idle)?.copy(crest = it.crest.pick(bytes), submitError = null) ?: it }
    }

    fun onRemoveCrest() = _state.update { (it as? EditAgeGroupUiState.Idle)?.copy(crest = it.crest.remove(), submitError = null) ?: it }

    /** Saves the changed fields, then the crest. A crest that fails keeps the screen open to say so. */
    fun save(ageGroupId: String) {
        val current = _state.value as? EditAgeGroupUiState.Idle ?: return
        if (!current.canSave) return
        _state.value = current.copy(isSubmitting = true, submitError = null, crestSaveFailed = false)
        viewModelScope.launch {
            try {
                if (current.fieldsChanged) updateAgeGroupUseCase(ageGroupId, current.toRequest())
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.edit_age_group_failed)
                _state.update { (it as? EditAgeGroupUiState.Idle)?.copy(isSubmitting = false, submitError = message) ?: it }
                return@launch
            }
            try {
                saveCrest(ageGroupId, current.crest)
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.edit_age_group_crest_failed)
                // The fields are saved: only the crest is left for the next Save.
                val saved = current.form.copy(name = current.form.name.trim())
                _state.update {
                    (it as? EditAgeGroupUiState.Idle)?.copy(
                        isSubmitting = false, original = saved, form = saved, crestSaveFailed = true, submitError = message,
                        fieldsSaved = it.fieldsSaved || current.fieldsChanged
                    ) ?: it
                }
                return@launch
            }
            _saved.emit(Unit)
        }
    }

    private suspend fun saveCrest(ageGroupId: String, crest: LogoDraft) {
        val picked = crest.picked
        when {
            picked != null -> uploadAgeGroupLogoUseCase(ageGroupId, picked)
            crest.removed -> deleteAgeGroupLogoUseCase(ageGroupId)
        }
    }

    /** Deletes the age group for good (after the screen's confirm). */
    fun delete(ageGroupId: String) {
        val current = _state.value as? EditAgeGroupUiState.Idle ?: return
        if (!current.canDelete || current.isDeleting || current.isSubmitting) return
        _state.value = current.copy(isDeleting = true, submitError = null)
        viewModelScope.launch {
            try {
                deleteAgeGroupUseCase(ageGroupId)
                _deleted.emit(Unit)
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.edit_age_group_delete_failed)
                _state.update { (it as? EditAgeGroupUiState.Idle)?.copy(isDeleting = false, submitError = message) ?: it }
            }
        }
    }
}
