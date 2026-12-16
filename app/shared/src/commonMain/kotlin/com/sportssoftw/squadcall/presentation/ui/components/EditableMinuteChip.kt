package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import org.jetbrains.compose.resources.painterResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.ic_edit

/**
 * A substitution's minute as a small chip with a pencil, on the rows whose minute can be changed (the design
 * canvas): "14'" and a 12dp pencil in a 26dp rounded chip. [dark]: on the live console; otherwise on a white card.
 * The row around it is what's tappable.
 */
@Composable
fun EditableMinuteChip(minute: String, dark: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier.height(26.dp).background(if (dark) Color.White.copy(alpha = 0.10f) else CarbonGray.copy(alpha = 0.07f), RoundedCornerShape(8.dp)).padding(start = 8.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            minute,
            color = if (dark) Color.White.copy(alpha = 0.88f) else DeepCarbon.copy(alpha = 0.78f),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp)
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            painterResource(Res.drawable.ic_edit),
            contentDescription = null,
            tint = if (dark) Color.White.copy(alpha = 0.7f) else DeepCarbon.copy(alpha = 0.62f),
            modifier = Modifier.size(12.dp)
        )
    }
}

@Preview
@Composable
private fun EditableMinuteChipPreview() {
    EditableMinuteChip("14'", dark = false)
}
