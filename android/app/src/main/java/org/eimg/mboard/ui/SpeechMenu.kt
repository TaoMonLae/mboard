package org.eimg.mboard.ui

import android.widget.FrameLayout
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.Modifier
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

/** Anchor to the 48 dp button. A history page can have 30 cards, so compose only opened menus. */
internal fun MBoardActivity.speechMenu(
    name: String, tint: Int, actions: () -> List<SpeechAction>
): FrameLayout {
    val anchor = FrameLayout(this)
    anchor.addView(iconButton(R.drawable.ic_overflow, name, tint) {
        if (anchor.childCount > 1) return@iconButton
        lateinit var menu: ComposeView
        val dismiss = { anchor.removeView(menu) }
        menu = material {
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
                    for (action in actions()) {
                        if (action.destructive) HorizontalDivider(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            color = scheme.outlineVariant.copy(alpha = .6f)
                        )
                        val ink = if (action.destructive) scheme.error else scheme.onSurface
                        DropdownMenuItem(
                            text = { Text(action.label, modifier = Modifier.padding(vertical = 8.dp)) },
                            leadingIcon = { Icon(painterResource(action.icon), contentDescription = null) },
                            enabled = action.enabled,
                            colors = MenuDefaults.itemColors(
                                textColor = ink,
                                leadingIconColor = if (action.destructive) ink else scheme.onSurfaceVariant
                            ),
                            onClick = {
                                if (menu.parent === anchor && action.enabled) {
                                    dismiss()
                                    action.run()
                                }
                            }
                        )
                    }
                }
            }
        }
        anchor.addView(menu, 0)
    }, -1, -1)
    return anchor
}
