package com.sportssoftw.squadcall.model

/** What an exercise's tags are grouped by, in the order shown. [single]: an exercise has at most one of the group. */
enum class ExerciseTagGroup(val single: Boolean = false) {
    MOMENT,
    PHASE,
    PRINCIPLE,
    TECHNICAL,
    PHYSICAL,
    TYPE,
    DIFFICULTY(single = true)
}

private val FOOTBALL_AND_FUTSAL = setOf(SportType.FOOTBALL, SportType.FUTSAL)

/**
 * The tags an exercise can have, in the order shown. The code sent and stored is the [name], so an
 * entry is never renamed. [sports] is always written out: a new sport has no tags until its own are added.
 */
enum class ExerciseTag(val group: ExerciseTagGroup, val sports: Set<SportType>) {
    ATTACKING_ORGANISATION(ExerciseTagGroup.MOMENT, FOOTBALL_AND_FUTSAL),
    DEFENSIVE_TRANSITION(ExerciseTagGroup.MOMENT, FOOTBALL_AND_FUTSAL),
    DEFENSIVE_ORGANISATION(ExerciseTagGroup.MOMENT, FOOTBALL_AND_FUTSAL),
    ATTACKING_TRANSITION(ExerciseTagGroup.MOMENT, FOOTBALL_AND_FUTSAL),
    SET_PIECES(ExerciseTagGroup.MOMENT, FOOTBALL_AND_FUTSAL),
    FLYING_GOALKEEPER(ExerciseTagGroup.MOMENT, setOf(SportType.FUTSAL)),

    BUILD_UP(ExerciseTagGroup.PHASE, FOOTBALL_AND_FUTSAL),
    CHANCE_CREATION(ExerciseTagGroup.PHASE, FOOTBALL_AND_FUTSAL),
    FINISHING(ExerciseTagGroup.PHASE, FOOTBALL_AND_FUTSAL),
    HIGH_PRESS(ExerciseTagGroup.PHASE, FOOTBALL_AND_FUTSAL),
    MID_BLOCK(ExerciseTagGroup.PHASE, FOOTBALL_AND_FUTSAL),
    LOW_BLOCK(ExerciseTagGroup.PHASE, FOOTBALL_AND_FUTSAL),

    PENETRATION(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),
    ATTACKING_SUPPORT(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),
    MOBILITY(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),
    WIDTH_AND_DEPTH(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),
    ATTACKING_UNITY(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),
    DELAY(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),
    DEFENSIVE_COVER(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),
    BALANCE(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),
    CONCENTRATION(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),
    DEFENSIVE_UNITY(ExerciseTagGroup.PRINCIPLE, FOOTBALL_AND_FUTSAL),

    PASSING(ExerciseTagGroup.TECHNICAL, FOOTBALL_AND_FUTSAL),
    RECEIVING(ExerciseTagGroup.TECHNICAL, FOOTBALL_AND_FUTSAL),
    RUNNING_WITH_BALL(ExerciseTagGroup.TECHNICAL, FOOTBALL_AND_FUTSAL),
    DRIBBLING(ExerciseTagGroup.TECHNICAL, FOOTBALL_AND_FUTSAL),
    SHOOTING(ExerciseTagGroup.TECHNICAL, FOOTBALL_AND_FUTSAL),
    CROSSING(ExerciseTagGroup.TECHNICAL, setOf(SportType.FOOTBALL)),
    HEADING(ExerciseTagGroup.TECHNICAL, setOf(SportType.FOOTBALL)),
    TACKLING(ExerciseTagGroup.TECHNICAL, FOOTBALL_AND_FUTSAL),
    INTERCEPTION(ExerciseTagGroup.TECHNICAL, FOOTBALL_AND_FUTSAL),

    ENDURANCE(ExerciseTagGroup.PHYSICAL, FOOTBALL_AND_FUTSAL),
    SPEED(ExerciseTagGroup.PHYSICAL, FOOTBALL_AND_FUTSAL),
    STRENGTH(ExerciseTagGroup.PHYSICAL, FOOTBALL_AND_FUTSAL),
    COORDINATION(ExerciseTagGroup.PHYSICAL, FOOTBALL_AND_FUTSAL),

    WARM_UP(ExerciseTagGroup.TYPE, FOOTBALL_AND_FUTSAL),
    TECHNICAL_DRILL(ExerciseTagGroup.TYPE, FOOTBALL_AND_FUTSAL),
    POSSESSION(ExerciseTagGroup.TYPE, FOOTBALL_AND_FUTSAL),
    SMALL_SIDED_GAME(ExerciseTagGroup.TYPE, FOOTBALL_AND_FUTSAL),
    FULL_GAME(ExerciseTagGroup.TYPE, FOOTBALL_AND_FUTSAL),
    FITNESS(ExerciseTagGroup.TYPE, FOOTBALL_AND_FUTSAL),
    GOALKEEPING(ExerciseTagGroup.TYPE, FOOTBALL_AND_FUTSAL),

    EASY(ExerciseTagGroup.DIFFICULTY, FOOTBALL_AND_FUTSAL),
    MEDIUM(ExerciseTagGroup.DIFFICULTY, FOOTBALL_AND_FUTSAL),
    HARD(ExerciseTagGroup.DIFFICULTY, FOOTBALL_AND_FUTSAL)
}

/** The tags offered for [sport], by group, without the groups that have none. */
fun exerciseTagsFor(sport: SportType): Map<ExerciseTagGroup, List<ExerciseTag>> =
    ExerciseTagGroup.entries
        .associateWith { group -> ExerciseTag.entries.filter { it.group == group && sport in it.sports } }
        .filterValues { it.isNotEmpty() }

fun exerciseTagOrNull(code: String): ExerciseTag? = ExerciseTag.entries.firstOrNull { it.name == code }

/**
 * The first rule these tag codes break, or null when they're fine. Another sport's tag is fine: an
 * exercise keeps the tags it had when its space or club changes sport.
 */
fun exerciseTagsProblem(codes: List<String>): String? {
    val tags = codes.map { exerciseTagOrNull(it) ?: return "The exercise has an unknown tag" }
    if (tags.toSet().size != tags.size) return "The exercise has the same tag twice"
    val singles = tags.map { it.group }.filter { it.single }
    if (singles.toSet().size != singles.size) return "The exercise can have only one difficulty"
    return null
}
