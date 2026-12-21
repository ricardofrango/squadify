package com.sportssoftw.squadcall.presentation.ui.training.designer

import androidx.compose.runtime.Composable
import com.sportssoftw.squadcall.model.ExerciseTag
import com.sportssoftw.squadcall.model.ExerciseTagGroup
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.tag_attacking_organisation
import squadcall.app.shared.generated.resources.tag_attacking_support
import squadcall.app.shared.generated.resources.tag_attacking_support_help
import squadcall.app.shared.generated.resources.tag_attacking_transition
import squadcall.app.shared.generated.resources.tag_attacking_unity
import squadcall.app.shared.generated.resources.tag_attacking_unity_help
import squadcall.app.shared.generated.resources.tag_balance
import squadcall.app.shared.generated.resources.tag_balance_help
import squadcall.app.shared.generated.resources.tag_build_up
import squadcall.app.shared.generated.resources.tag_chance_creation
import squadcall.app.shared.generated.resources.tag_concentration
import squadcall.app.shared.generated.resources.tag_concentration_help
import squadcall.app.shared.generated.resources.tag_coordination
import squadcall.app.shared.generated.resources.tag_crossing
import squadcall.app.shared.generated.resources.tag_defensive_cover
import squadcall.app.shared.generated.resources.tag_defensive_cover_help
import squadcall.app.shared.generated.resources.tag_defensive_organisation
import squadcall.app.shared.generated.resources.tag_defensive_transition
import squadcall.app.shared.generated.resources.tag_defensive_unity
import squadcall.app.shared.generated.resources.tag_defensive_unity_help
import squadcall.app.shared.generated.resources.tag_delay
import squadcall.app.shared.generated.resources.tag_delay_help
import squadcall.app.shared.generated.resources.tag_dribbling
import squadcall.app.shared.generated.resources.tag_easy
import squadcall.app.shared.generated.resources.tag_endurance
import squadcall.app.shared.generated.resources.tag_finishing
import squadcall.app.shared.generated.resources.tag_fitness
import squadcall.app.shared.generated.resources.tag_flying_goalkeeper
import squadcall.app.shared.generated.resources.tag_full_game
import squadcall.app.shared.generated.resources.tag_goalkeeping
import squadcall.app.shared.generated.resources.tag_group_difficulty
import squadcall.app.shared.generated.resources.tag_group_moment
import squadcall.app.shared.generated.resources.tag_group_phase
import squadcall.app.shared.generated.resources.tag_group_physical
import squadcall.app.shared.generated.resources.tag_group_principle
import squadcall.app.shared.generated.resources.tag_group_technical
import squadcall.app.shared.generated.resources.tag_group_type
import squadcall.app.shared.generated.resources.tag_hard
import squadcall.app.shared.generated.resources.tag_heading
import squadcall.app.shared.generated.resources.tag_high_press
import squadcall.app.shared.generated.resources.tag_interception
import squadcall.app.shared.generated.resources.tag_low_block
import squadcall.app.shared.generated.resources.tag_medium
import squadcall.app.shared.generated.resources.tag_mid_block
import squadcall.app.shared.generated.resources.tag_mobility
import squadcall.app.shared.generated.resources.tag_mobility_help
import squadcall.app.shared.generated.resources.tag_passing
import squadcall.app.shared.generated.resources.tag_penetration
import squadcall.app.shared.generated.resources.tag_penetration_help
import squadcall.app.shared.generated.resources.tag_possession
import squadcall.app.shared.generated.resources.tag_receiving
import squadcall.app.shared.generated.resources.tag_running_with_ball
import squadcall.app.shared.generated.resources.tag_set_pieces
import squadcall.app.shared.generated.resources.tag_shooting
import squadcall.app.shared.generated.resources.tag_small_sided_game
import squadcall.app.shared.generated.resources.tag_speed
import squadcall.app.shared.generated.resources.tag_strength
import squadcall.app.shared.generated.resources.tag_tackling
import squadcall.app.shared.generated.resources.tag_technical_drill
import squadcall.app.shared.generated.resources.tag_warm_up
import squadcall.app.shared.generated.resources.tag_width_and_depth
import squadcall.app.shared.generated.resources.tag_width_and_depth_help

// Every tag and group is listed, so one added without its text doesn't compile.

@Composable
fun ExerciseTagGroup.label(): String = stringResource(
    when (this) {
        ExerciseTagGroup.MOMENT -> Res.string.tag_group_moment
        ExerciseTagGroup.PHASE -> Res.string.tag_group_phase
        ExerciseTagGroup.PRINCIPLE -> Res.string.tag_group_principle
        ExerciseTagGroup.TECHNICAL -> Res.string.tag_group_technical
        ExerciseTagGroup.PHYSICAL -> Res.string.tag_group_physical
        ExerciseTagGroup.TYPE -> Res.string.tag_group_type
        ExerciseTagGroup.DIFFICULTY -> Res.string.tag_group_difficulty
    }
)

@Composable
fun ExerciseTag.label(): String = stringResource(
    when (this) {
        ExerciseTag.ATTACKING_ORGANISATION -> Res.string.tag_attacking_organisation
        ExerciseTag.DEFENSIVE_TRANSITION -> Res.string.tag_defensive_transition
        ExerciseTag.DEFENSIVE_ORGANISATION -> Res.string.tag_defensive_organisation
        ExerciseTag.ATTACKING_TRANSITION -> Res.string.tag_attacking_transition
        ExerciseTag.SET_PIECES -> Res.string.tag_set_pieces
        ExerciseTag.FLYING_GOALKEEPER -> Res.string.tag_flying_goalkeeper
        ExerciseTag.BUILD_UP -> Res.string.tag_build_up
        ExerciseTag.CHANCE_CREATION -> Res.string.tag_chance_creation
        ExerciseTag.FINISHING -> Res.string.tag_finishing
        ExerciseTag.HIGH_PRESS -> Res.string.tag_high_press
        ExerciseTag.MID_BLOCK -> Res.string.tag_mid_block
        ExerciseTag.LOW_BLOCK -> Res.string.tag_low_block
        ExerciseTag.PENETRATION -> Res.string.tag_penetration
        ExerciseTag.ATTACKING_SUPPORT -> Res.string.tag_attacking_support
        ExerciseTag.MOBILITY -> Res.string.tag_mobility
        ExerciseTag.WIDTH_AND_DEPTH -> Res.string.tag_width_and_depth
        ExerciseTag.ATTACKING_UNITY -> Res.string.tag_attacking_unity
        ExerciseTag.DELAY -> Res.string.tag_delay
        ExerciseTag.DEFENSIVE_COVER -> Res.string.tag_defensive_cover
        ExerciseTag.BALANCE -> Res.string.tag_balance
        ExerciseTag.CONCENTRATION -> Res.string.tag_concentration
        ExerciseTag.DEFENSIVE_UNITY -> Res.string.tag_defensive_unity
        ExerciseTag.PASSING -> Res.string.tag_passing
        ExerciseTag.RECEIVING -> Res.string.tag_receiving
        ExerciseTag.RUNNING_WITH_BALL -> Res.string.tag_running_with_ball
        ExerciseTag.DRIBBLING -> Res.string.tag_dribbling
        ExerciseTag.SHOOTING -> Res.string.tag_shooting
        ExerciseTag.CROSSING -> Res.string.tag_crossing
        ExerciseTag.HEADING -> Res.string.tag_heading
        ExerciseTag.TACKLING -> Res.string.tag_tackling
        ExerciseTag.INTERCEPTION -> Res.string.tag_interception
        ExerciseTag.ENDURANCE -> Res.string.tag_endurance
        ExerciseTag.SPEED -> Res.string.tag_speed
        ExerciseTag.STRENGTH -> Res.string.tag_strength
        ExerciseTag.COORDINATION -> Res.string.tag_coordination
        ExerciseTag.WARM_UP -> Res.string.tag_warm_up
        ExerciseTag.TECHNICAL_DRILL -> Res.string.tag_technical_drill
        ExerciseTag.POSSESSION -> Res.string.tag_possession
        ExerciseTag.SMALL_SIDED_GAME -> Res.string.tag_small_sided_game
        ExerciseTag.FULL_GAME -> Res.string.tag_full_game
        ExerciseTag.FITNESS -> Res.string.tag_fitness
        ExerciseTag.GOALKEEPING -> Res.string.tag_goalkeeping
        ExerciseTag.EASY -> Res.string.tag_easy
        ExerciseTag.MEDIUM -> Res.string.tag_medium
        ExerciseTag.HARD -> Res.string.tag_hard
    }
)

/** What a principle of play means, in a few words; null for the other tags, which say it themselves. */
@Composable
internal fun ExerciseTag.explanation(): String? = when (this) {
    ExerciseTag.PENETRATION -> Res.string.tag_penetration_help
    ExerciseTag.ATTACKING_SUPPORT -> Res.string.tag_attacking_support_help
    ExerciseTag.MOBILITY -> Res.string.tag_mobility_help
    ExerciseTag.WIDTH_AND_DEPTH -> Res.string.tag_width_and_depth_help
    ExerciseTag.ATTACKING_UNITY -> Res.string.tag_attacking_unity_help
    ExerciseTag.DELAY -> Res.string.tag_delay_help
    ExerciseTag.DEFENSIVE_COVER -> Res.string.tag_defensive_cover_help
    ExerciseTag.BALANCE -> Res.string.tag_balance_help
    ExerciseTag.CONCENTRATION -> Res.string.tag_concentration_help
    ExerciseTag.DEFENSIVE_UNITY -> Res.string.tag_defensive_unity_help
    else -> null
}?.let { stringResource(it) }

/** The principles of play with the ball; the group's others are without it. */
internal val PrinciplesWithBall = setOf(
    ExerciseTag.PENETRATION, ExerciseTag.ATTACKING_SUPPORT, ExerciseTag.MOBILITY, ExerciseTag.WIDTH_AND_DEPTH, ExerciseTag.ATTACKING_UNITY
)
