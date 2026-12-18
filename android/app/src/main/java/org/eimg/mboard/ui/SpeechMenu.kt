package org.eimg.mboard.ui

import android.widget.FrameLayout
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.SecureFlagPolicy
import org.eimg.mboard.R

internal class SpeechAction(
    val label: String, val icon: Int, val enabled: Boolean = true,
    val destructive: Boolean = false, val run: () -> Unit
)

/** A history page can have 30 cards, so compose only opened menus. */
internal fun MBoardActivity.speechMenu(
    name: String, tint: Int, actions: () -> List<SpeechAction>
): FrameLayout {
    val anchor = FrameLayout(this)
    anchor.addView(iconButton(R.drawable.ic_overflow, name, tint) {
        if (anchor.childCount > 1) return@iconButton
        lateinit var menu: ComposeView
        val dismiss = { anchor.removeView(menu) }
        menu = material {
            NoteMenu(actions(), dismiss) { action ->
                if (menu.parent === anchor && action.enabled) {
                    dismiss()
                    action.run()
                }
            }
        }
        anchor.addView(menu, 0)
    }, -1, -1)
    return anchor
}

@Composable
private fun NoteMenu(entries: List<SpeechAction>, dismiss: () -> Unit, select: (SpeechAction) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        DropdownMenu(
            expanded = true,
            onDismissRequest = dismiss,
            properties = PopupProperties(focusable = true, securePolicy = SecureFlagPolicy.SecureOn),
            offset = DpOffset(0.dp, 4.dp),
            modifier = Modifier.widthIn(min = 196.dp),
            shape = RoundedCornerShape(20.dp),
            containerColor = scheme.surfaceContainerHigh,
            shadowElevation = 6.dp
        ) {
            entries.forEachIndexed { index, action ->
                if (action.destructive && entries.getOrNull(index - 1)?.destructive == false) {
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        color = scheme.outlineVariant.copy(alpha = .6f))
                }
                ActionRow(action, select)
            }
        }
    }
}

@Composable
private fun ActionRow(action: SpeechAction, select: (SpeechAction) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    DropdownMenuItem(
        text = { Text(action.label, modifier = Modifier.padding(vertical = 8.dp)) },
        leadingIcon = { Icon(painterResource(action.icon), contentDescription = null) },
        enabled = action.enabled,
        colors = MenuDefaults.itemColors(
            textColor = if (action.destructive) scheme.error else scheme.onSurface,
            leadingIconColor = if (action.destructive) scheme.error else scheme.onSurfaceVariant
        ),
        onClick = { select(action) }
    )
}
