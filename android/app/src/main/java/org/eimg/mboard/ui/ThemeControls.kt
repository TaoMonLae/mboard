package org.eimg.mboard.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

@Composable
internal fun AppearancePicker(prefs: Prefs, refresh: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = LocalConfiguration.current.fontScale > 1.25f || maxWidth < 300.dp
        AppearanceChoices(prefs, stacked, refresh)
    }
}

@Composable
private fun AppearanceChoices(prefs: Prefs, stacked: Boolean, refresh: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val modes = listOf("Auto", "Light", "Dark")
    @Composable
    fun choices(labels: List<String>, selected: Int, change: (Int) -> Unit) {
        if (stacked) {
            labels.forEachIndexed { index, label ->
                Surface(selected = index == selected, onClick = { if (selected != index) change(index) },
                    shape = RoundedCornerShape(20.dp),
                    color = if (selected == index) colors.secondaryContainer else colors.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), color = colors.onSurface)
                        if (index == selected) SegmentedButtonDefaults.Icon(true)
                    }
                }
            }
            return
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                SegmentedButton(selected = index == selected,
                    onClick = { if (selected != index) change(index) },
                    shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(label)
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("App appearance", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        choices(modes, prefs.appearance) { prefs.set("appearance", it); refresh() }
        if (Build.VERSION.SDK_INT >= 31) {
            Text("App and System keyboard colors", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 6.dp), color = colors.onSurface)
            choices(listOf("System colors", "MBoard Blue"), if (prefs.systemColors) 0 else 1) {
                prefs.set("systemColors", it == 0)
                refresh()
            }
        }
    }
}

@Composable
internal fun KeyboardGallery(selected: Int, hasPhoto: Boolean, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val columns = if (LocalConfiguration.current.fontScale > 1.3f) 1 else 2
    val items = if (hasPhoto) BoardStyle.presets + BoardStyle.PHOTO else BoardStyle.presets
    // Give System its own row so the two fixed neutral options sit together below it.
    val rows = listOf(items.take(1)) + items.drop(1).chunked(columns)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { id ->
                    val active = selected == id
                    val p = remember(id, context) { BoardStyle.palette(id, context) }
                    val fill by animateColorAsState(if (active) colors.secondaryContainer else colors.surfaceContainer)
                    Surface(selected = active, onClick = { choose(id) }, modifier = Modifier.weight(1f),
                        color = fill, shape = RoundedCornerShape(20.dp),
                        border = if (active) BorderStroke(1.dp, colors.primary.copy(alpha = .4f)) else null) {
                        Column(Modifier.padding(10.dp)) {
                            Canvas(Modifier.fillMaxWidth().height(44.dp)) {
                                drawRoundRect(Color(p.base), cornerRadius = CornerRadius(12.dp.toPx()))
                                val gap = 3.dp.toPx()
                                val unit = (size.width - gap * 3) / 7
                                val height = (size.height - gap * 5) / 2
                                for (row in 0..1) for (col in 0..6) {
                                    val color = when {
                                        row == 0 -> p.card
                                        col == 6 -> p.accent
                                        else -> p.soft
                                    }
                                    if (row == 1 && col in 2..4) continue
                                    val width = if (row == 1 && col == 1) unit * 4 else unit
                                    drawRoundRect(Color(color),
                                        Offset(gap * 2 + unit * col, gap * 2 + row * (height + gap)),
                                        Size(width - gap, height), CornerRadius(5.dp.toPx()))
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(BoardStyle.names[id], Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurface)
                                if (active) SegmentedButtonDefaults.Icon(true)
                            }
                        }
                    }
                }
                if (pair.size < columns && pair.first() != 0) Spacer(Modifier.weight(1f))
            }
        }
    }
}
