package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The crest of the club an age group plays for (the coach app's age groups, "Povoense - Sub 11"): its
// image, or the club's initials on the club's colour. Shared so Edit age group can show it.

/**
 * A club's initials for its crest placeholder: the first letters of its first two words, leaving out a
 * short prefix like "CF" or "GD" when there's more ("CF Santa Iria" → "SI"), or the first two letters of a
 * single word ("Povoense" → "PO").
 */
fun clubInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val meaningful = words.filter { it.length > 2 }.ifEmpty { words }
    return when {
        meaningful.isEmpty() -> "?"
        meaningful.size == 1 -> meaningful.single().take(2).uppercase()
        else -> meaningful.take(2).joinToString("") { it.first().uppercase() }
    }
}

/** A club's placeholder colour: always the same for the same name, so its age groups match. */
fun clubColor(name: String): Color = CrestColors[(name.trim().lowercase().hashCode() and Int.MAX_VALUE) % CrestColors.size]

private val CrestColors = listOf(
    Color(0xFFC62828), Color(0xFF1565C0), Color(0xFF00695C), Color(0xFF6A1B9A),
    Color(0xFFEF6C00), Color(0xFF4E342E), Color(0xFF283593), Color(0xFFAD1457)
)

/** A club's crest by its [name] and image path ([picked], an image not uploaded yet): its image, or its initials on its colour. */
@Composable
fun ClubCrest(name: String, logoUrl: String?, size: Dp = 40.dp, picked: ByteArray? = null) {
    ClubLogo(
        logoUrl = logoUrl,
        initials = clubInitials(name),
        size = size,
        shape = RoundedCornerShape(size * 0.22f),
        background = if (logoUrl != null || picked != null) Color.White else clubColor(name),
        initialsColor = Color.White,
        initialsStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = (size.value * 0.32f).sp),
        picked = picked
    )
}
