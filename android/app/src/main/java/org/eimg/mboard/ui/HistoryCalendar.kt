package org.eimg.mboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import org.eimg.mboard.R
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields

@Composable
internal fun HistoryCalendar(
    days: Set<LocalDate>, selected: LocalDate?, dismiss: () -> Unit,
    title: String = "Notes by date", select: (LocalDate) -> Unit
) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(
        securePolicy = SecureFlagPolicy.SecureOn, usePlatformDefaultWidth = false
    )) {
        Surface(Modifier.padding(16.dp).widthIn(max = 420.dp).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            CalendarContent(days, selected, dismiss, title, select)
        }
    }
}

@Composable
private fun CalendarContent(
    days: Set<LocalDate>, selected: LocalDate?, dismiss: () -> Unit, heading: String, select: (LocalDate) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val config = LocalConfiguration.current
    val locale = config.locales[0]
    val months = remember(days) { days.map { YearMonth.from(it) }.distinct().sorted() }
    var index by remember(days, selected) {
        val initial = selected?.let { months.indexOf(YearMonth.from(it)) } ?: -1
        mutableIntStateOf(if (initial >= 0) initial else months.lastIndex)
    }
    val month = months[index]
    val title = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
    val full = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(heading, Modifier.weight(1f).padding(start = 12.dp),
                style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = dismiss) {
                Icon(painterResource(R.drawable.ic_close), "Close calendar")
            }
        }
        Row(Modifier.padding(vertical = 8.dp).fillMaxWidth()
            .background(scheme.secondaryContainer, RoundedCornerShape(18.dp)),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = index > 0, onClick = { if (index > 0) index-- }) {
                Icon(painterResource(R.drawable.ic_chevron), "Previous month", Modifier.rotate(180f))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                var choosing by remember { mutableStateOf(false) }
                TextButton(enabled = months.size > 1, onClick = { choosing = true }) {
                    Text(title.format(month), Modifier.weight(1f, fill = false), color = scheme.onSecondaryContainer,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                    if (months.size > 1) Icon(painterResource(R.drawable.ic_down), null)
                }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false },
                    shape = RoundedCornerShape(16.dp), containerColor = scheme.surfaceContainerHigh) {
                    for (i in months.indices.reversed()) {
                        DropdownMenuItem(text = { Text(title.format(months[i])) },
                            onClick = { index = i; choosing = false })
                    }
                }
            }
            IconButton(enabled = index < months.lastIndex, onClick = { if (index < months.lastIndex) index++ }) {
                Icon(painterResource(R.drawable.ic_chevron), "Next month")
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (config.fontScale > 1.3f || maxWidth < 264.dp) {
                Column {
                    for (date in days.filter { YearMonth.from(it) == month }.sorted()) {
                        TextButton(onClick = { select(date) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(full.format(date))
                        }
                    }
                }
            } else {
                val first = WeekFields.of(locale).firstDayOfWeek
                val offset = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
                Column {
                    Row {
                        repeat(7) { day ->
                            Box(Modifier.weight(1f).height(32.dp), contentAlignment = Alignment.Center) {
                                Text(first.plus(day.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                                    style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                            }
                        }
                    }
                    repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
                        Row {
                            repeat(7) { weekday ->
                                val number = week * 7 + weekday - offset + 1
                                val cell = Modifier.weight(1f).height(48.dp)
                                if (number in 1..month.lengthOfMonth()) {
                                    val date = month.atDay(number)
                                    CalendarDay(cell, String.format(locale, "%d", number), full.format(date),
                                        date in days, date == selected) { select(date) }
                                } else Spacer(cell)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDay(
    modifier: Modifier, number: String, description: String, saved: Boolean, active: Boolean, select: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val ink = when {
        active -> scheme.onPrimary
        saved -> scheme.primary
        else -> scheme.onSurface.copy(alpha = .35f)
    }
    val target = if (saved) modifier.clip(CircleShape).clickable(onClick = select)
        .semantics { contentDescription = description } else modifier
    Box(target, contentAlignment = Alignment.Center) {
        val circle = Modifier.size(38.dp)
        Box(if (active) circle.background(scheme.primary, CircleShape) else circle,
            contentAlignment = Alignment.Center) {
            Text(number, color = ink, style = if (saved) MaterialTheme.typography.titleMedium
                else MaterialTheme.typography.bodyMedium)
            if (saved) Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
                .size(4.dp).background(ink, CircleShape))
        }
    }
}
