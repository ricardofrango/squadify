package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.ClubChrome
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.*
import kotlin.time.Instant

/*
 * The filter chip and the bottom sheets behind it, shared by Full stats and the call-up screen: a chip
 * names the current choice and opens a sheet to change it.
 */

/**
 * A filter's chip: its current choice, tapped to open the sheet. [active] is the dark chip (a filter that
 * is on, or Full stats' always-dark chips); inactive is white with a grey border. [icon] gets the text
 * colour, so it matches either look.
 */
@Composable
fun FilterSheetChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    icon: (@Composable (Color) -> Unit)? = null
) {
    val contentColor = if (active) Color.White else DeepCarbon
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (active) ClubChrome else Color.White,
        border = if (active) null else BorderStroke(1.dp, InactiveChipBorder),
        modifier = modifier
    ) {
        Row(Modifier.height(36.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                icon(contentColor)
                Spacer(Modifier.width(6.dp))
            }
            Text(text, color = contentColor, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val InactiveChipBorder = Color(0xFFD6D6D6)

/** A bottom sheet with a bold [title] and its [content], as tall as the content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheetFrame(onDismiss: () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Color.White) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 20.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
            content()
        }
    }
}

/** The sheet's full-width action button. */
@Composable
fun SheetButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ClubChrome, contentColor = Color.White)
    ) { Text(text) }
}

/**
 * A filter's choices, the selected one marked with a green dot; picking one applies it. [subtitle] is a
 * line under the title; [sublabel] a smaller line under an option (none when it returns null).
 */
@Composable
fun <T> OptionsSheet(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    sublabel: (@Composable (T) -> String?)? = null
) {
    FilterSheetFrame(onDismiss, title) {
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DeepCarbon.copy(alpha = 0.7f), modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(8.dp))
        options.forEach { option ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onSelected(option) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(label(option), style = MaterialTheme.typography.bodyLarge, color = DeepCarbon)
                    sublabel?.invoke(option)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = DeepCarbon.copy(alpha = 0.7f)) }
                }
                if (option == selected) Box(Modifier.size(10.dp).background(PitchGreen, CircleShape))
            }
        }
    }
}

/** From / to within the season, up to today. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateRangeSheet(
    seasonStart: LocalDate,
    seasonEnd: LocalDate,
    today: LocalDate,
    from: LocalDate?,
    to: LocalDate?,
    onApply: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    fun LocalDate.millis() = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
    fun Long.date() = Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.UTC).date
    val first = seasonStart.millis()
    val last = minOf(today, seasonEnd).millis()
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = from?.millis(),
        initialSelectedEndDateMillis = to?.millis(),
        selectableDates = remember(first, last) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in first..last
            }
        }
    )
    FilterSheetFrame(onDismiss, stringResource(Res.string.fs_period_custom)) {
        // Shrinks to the space left (it scrolls its months), so Apply stays on screen on a phone lying down.
        DateRangePicker(state = pickerState, colors = squadcallDatePickerColors(), modifier = Modifier.weight(1f, fill = false).heightIn(max = 460.dp), title = null, headline = null, showModeToggle = false)
        val start = pickerState.selectedStartDateMillis
        val end = pickerState.selectedEndDateMillis ?: start
        SheetButton(stringResource(Res.string.btn_apply), { if (start != null && end != null) onApply(start.date(), end.date()) }, enabled = start != null)
    }
}

@Composable
fun CalendarIcon(color: Color) {
    Box(Modifier.size(14.dp).drawBehind {
        val s = 1.6.dp.toPx()
        drawRoundRect(color, topLeft = Offset(0f, size.height * 0.15f), size = Size(size.width, size.height * 0.85f), style = Stroke(s), cornerRadius = CornerRadius(2.dp.toPx()))
        drawLine(color, Offset(0f, size.height * 0.42f), Offset(size.width, size.height * 0.42f), s)
    })
}
