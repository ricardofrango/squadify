package com.sportssoftw.squadcall.model

import kotlinx.serialization.Serializable

const val DIAGRAM_MAX_STEPS = 10
const val DIAGRAM_MAX_ITEMS = 40

/** The most characters a player's label shows, as the user counts them ([visibleLength]). */
const val DIAGRAM_LABEL_MAX = 3

/**
 * A training exercise drawn on a pitch: what's on it ([items]) and where each one is at every step
 * ([steps]), which the app plays as an animation. Kept as data, never as an image. See [problem] for
 * its rules.
 */
@Serializable
data class ExerciseDiagram(
    val version: Int = 1,
    val pitch: DiagramPitch,
    val items: List<DiagramItem>,
    val steps: List<DiagramStep>
)

/** The area shown: the whole pitch, a half with its goal at the top, or [NONE]: a plain green (or court) with no lines. */
enum class DiagramPitch { FULL, HALF, NONE }

/** What can be put on the pitch. [turns]: the app lets the coach rotate it. */
enum class DiagramItemKind(
    val takesColor: Boolean = false,
    val takesLabel: Boolean = false,
    val turns: Boolean = false
) {
    PLAYER(takesColor = true, takesLabel = true),
    GOALKEEPER(takesColor = true, takesLabel = true),
    BALL,
    CONE(takesColor = true),
    DISC(takesColor = true),
    POLE(takesColor = true),
    MINI_GOAL(turns = true),
    GOAL(turns = true),
    MANNEQUIN(turns = true),
    HURDLE(turns = true),
    LADDER(turns = true)
}

enum class DiagramColor { RED, BLUE, YELLOW, ORANGE, WHITE, BLACK, PURPLE, PINK }

/** [id] is unique in its diagram; the steps place the item by it. */
@Serializable
data class DiagramItem(
    val id: String,
    val kind: DiagramItemKind,
    val color: DiagramColor? = null,
    val label: String? = null
)

/** Where every item is at one step, by item id. */
@Serializable
data class DiagramStep(val positions: Map<String, DiagramPosition>)

/** [x] and [y] go from 0 to 1 across the area shown, from its top left; [rotation] is in degrees. */
@Serializable
data class DiagramPosition(val x: Float, val y: Float, val rotation: Int = 0)

/** The first rule this drawing breaks, or null when it's fine. */
fun ExerciseDiagram.problem(): String? {
    if (items.isEmpty()) return "The drawing needs at least one item"
    if (steps.isEmpty()) return "The drawing needs at least one step"
    if (steps.size > DIAGRAM_MAX_STEPS) return "The drawing can have at most $DIAGRAM_MAX_STEPS steps"
    if (items.size > DIAGRAM_MAX_ITEMS) return "The drawing can have at most $DIAGRAM_MAX_ITEMS items"
    val ids = items.map { it.id }.toSet()
    if (ids.size != items.size) return "Two items in the drawing have the same id"
    if (items.any { it.color != null && !it.kind.takesColor }) return "An item in the drawing can't have a colour"
    for (item in items) {
        val label = item.label ?: continue
        if (!item.kind.takesLabel) return "Only players in the drawing can have a label"
        if (label.trim().visibleLength() !in 1..DIAGRAM_LABEL_MAX) {
            return "A player's label must have 1 to $DIAGRAM_LABEL_MAX characters"
        }
    }
    if (steps.any { it.positions.keys != ids }) return "Every step must place every item in the drawing, and no other"
    val positions = steps.flatMap { it.positions.values }
    if (positions.any { it.x !in 0f..1f || it.y !in 0f..1f }) return "An item is outside the pitch"
    if (positions.any { it.rotation !in 0..359 }) return "An item's rotation must be from 0 to 359 degrees"
    if (version != 1) return "This version of the drawing isn't supported"
    return null
}

private const val ZERO_WIDTH_JOINER = 0x200D
private val VARIATION_SELECTORS = 0xFE00..0xFE0F
private val SKIN_TONES = 0x1F3FB..0x1F3FF
private val EMOJI_TAGS = 0xE0020..0xE007F
private val FLAG_LETTERS = 0x1F1E6..0x1F1FF
private val COMBINING_MARKS =
    setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK)

/**
 * How many characters the user sees: an emoji counts once, with its skin tone, variation or joined
 * emojis, and so do a flag and an accented letter. Written by hand because `common` is also compiled
 * for iOS and the web, which don't have Java's text classes.
 */
fun String.visibleLength(): Int {
    var count = 0
    var joined = false
    var halfFlag = false
    var i = 0
    while (i < length) {
        val char = this[i]
        val isPair = char.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()
        val code = if (isPair) 0x10000 + ((char.code - 0xD800) shl 10) + (this[i + 1].code - 0xDC00) else char.code
        i += if (isPair) 2 else 1

        val extendsPrevious = code == ZERO_WIDTH_JOINER || code in VARIATION_SELECTORS || code in EMOJI_TAGS ||
            (code in SKIN_TONES && count > 0) || (!isPair && char.category in COMBINING_MARKS)
        val endsFlag = halfFlag && code in FLAG_LETTERS
        if (!extendsPrevious && !joined && !endsFlag) count++
        joined = code == ZERO_WIDTH_JOINER && count > 0
        halfFlag = code in FLAG_LETTERS && !endsFlag
    }
    return count
}
