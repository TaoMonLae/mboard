package org.eimg.mboard.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import org.eimg.mboard.R

/** Android owns both setup steps. Recheck the actual state whenever Settings or the picker closes. */
@Composable
internal fun KeyboardSetup(step: Int, enable: () -> Unit, choose: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = LocalDensity.current.fontScale > 1.2f || maxWidth < 300.dp
        SetupCard(step, compact, enable, choose)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupCard(step: Int, compact: Boolean, enable: () -> Unit, choose: () -> Unit) {
    var expanded by remember(step) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    // Keep the practice field in place when the selected keyboard changes.
    val showSummary = step == 2 || (step == 1 && WindowInsets.isImeVisible)
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.secondaryContainer) {
        AnimatedContent(showSummary && !expanded) { summary ->
            if (summary) {
                Surface(onClick = { if (step == 2) expanded = true else choose() }, color = colors.secondaryContainer) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_keyboard), null, tint = colors.primary)
                        Text(if (step == 2) "MBoard selected" else "Choose keyboard",
                            Modifier.weight(1f).padding(horizontal = 12.dp),
                            style = MaterialTheme.typography.titleMedium)
                        if (step == 2) Text("Manage", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        else Icon(painterResource(R.drawable.ic_down), null, tint = colors.primary)
                    }
                }
            } else {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (step == 2) "ကီးဘုတ် အသင့်ဖြစ်ပါပြီ" else "Keyboard ထည့်ရန်",
                            Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, lineHeight = 34.sp)
                        if (step == 2) IconButton(onClick = { expanded = false }) {
                            Icon(painterResource(R.drawable.ic_close), "Close setup")
                        } else if (!compact) Text("${step + 1} / 2", style = MaterialTheme.typography.labelLarge)
                    }
                    if (step < 2) {
                        Text(if (step == 0) "Android Settings တွင် MBoard ကို ဖွင့်ပြီး ဒီနေရာသို့ ပြန်လာပါ။"
                            else "ကီးဘုတ်စာရင်းထဲမှ MBoard ကို ရွေးပါ။",
                            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 25.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = if (step == 0) enable else choose,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(if (step == 0) "Enable MBoard" else "Choose keyboard")
                    }
                    if (step > 0) TextButton(onClick = enable, modifier = Modifier.fillMaxWidth()) {
                        Text("Keyboard settings")
                    }
                }
            }
        }
    }
}
