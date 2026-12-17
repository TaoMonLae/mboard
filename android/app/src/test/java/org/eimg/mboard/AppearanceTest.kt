package org.eimg.mboard

import android.graphics.Insets
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.*
import org.eimg.mboard.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Use the merged semantics that expose the navigation label and action to TalkBack. */
internal fun View.materialAction(label: String): SemanticsNode {
    fun SemanticsNode.tree(): Sequence<SemanticsNode> = sequence {
        yield(this@tree)
        children.forEach { yieldAll(it.tree()) }
    }
    return descendants().filterIsInstance<RootForTest>().flatMap {
        it.semanticsOwner.rootSemanticsNode.tree()
    }.single { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true &&
        SemanticsActions.OnClick in it.config }
}

internal fun View.clickMaterial(label: String) {
    val node = materialAction(label)
    assertFalse(SemanticsProperties.Disabled in node.config)
    assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
}

@RunWith(RobolectricTestRunner::class)
class AppearanceTest {
    @Test fun onlyTappableNavigationNeedsDeviceContrastWhenAppBrightnessDiffers() {
        val device = RuntimeEnvironment.getApplication()
        Prefs(device).set("appearance", if (device.night) 1 else 2)
        Robolectric.buildActivity(Practice::class.java).setup().use {
            val screen = it.get()
            val page = screen.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            val bottom = Insets.of(0, 0, 0, 96)
            val buttons = WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(), bottom)
                .setInsets(WindowInsets.Type.tappableElement(), bottom).build()
            page.dispatchApplyWindowInsets(buttons)
            assertEquals(96, page.foreground.intrinsicHeight)
            val gesture = WindowInsets.Builder(buttons)
                .setInsets(WindowInsets.Type.tappableElement(), Insets.NONE).build()
            page.dispatchApplyWindowInsets(gesture)
            assertNull(page.foreground)
        }
    }

    @Test fun homeAndDetailPagesKeepTheSameCenteredColumnAfterResize() {
        val pages = listOf(Practice::class.java, Preferences::class.java, ReadingVoicesActivity::class.java,
            Models::class.java, HandwritingSettings::class.java, Themes::class.java, Help::class.java,
            SavedTextActivity::class.java)
        for (page in pages) {
            val controller = Robolectric.buildActivity(page)
            // Handwriting builds its column before onStart queries the device-only ML Kit runtime.
            if (page == HandwritingSettings::class.java) controller.create() else controller.setup()
            controller.use {
                val screen = it.get()
                val scroll = screen.window.decorView.descendants().filterIsInstance<ScrollView>().first()
                val column = scroll.getChildAt(0)
                for (width in listOf(840, 1280, 280)) {
                    scroll.measure(View.MeasureSpec.makeMeasureSpec(screen.dp(width), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(screen.dp(360), View.MeasureSpec.EXACTLY))
                    scroll.layout(0, 0, scroll.measuredWidth, scroll.measuredHeight)
                    val label = "${page.simpleName} at $width dp"
                    assertEquals(label, screen.dp(minOf(width, 640)), column.width)
                    assertEquals(label, (scroll.width - column.width) / 2, column.left)
                }
            }
        }
    }

    @Test fun practiceReflectsChangesFromTheOpenKeyboard() {
        Robolectric.buildActivity(Practice::class.java).setup().use {
            val screen = it.get()
            val prefs = Prefs(screen)
            val row = screen.window.decorView.descendants().filterIsInstance<TextView>()
                .single { v -> v.text.toString().startsWith("Themes\n") }
            prefs.set("theme", BoardStyle.NATURAL_DARK)
            assertEquals("Themes\nNatural Dark", row.text.toString())
            prefs.set("theme", 6)
            assertEquals("Themes\nPhoto", row.text.toString())
        }
    }

    @Test fun tabBackgroundExtendsBehindGesturesUntilTheKeyboardOpens() {
        Robolectric.buildActivity(Practice::class.java).setup().use {
            val screen = it.get()
            val page = screen.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
            val tabs = page.getChildAt(page.childCount - 1)
            val gestures = WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .setVisible(WindowInsets.Type.ime(), false).build()
            val typing = WindowInsets.Builder(gestures)
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 600))
                .setVisible(WindowInsets.Type.ime(), true).build()

            page.dispatchApplyWindowInsets(typing)
            assertEquals(View.GONE, tabs.visibility)
            assertEquals(600, page.paddingBottom)

            page.dispatchApplyWindowInsets(gestures)
            assertEquals(View.VISIBLE, tabs.visibility)
            assertEquals(screen.colors.card, (tabs.background as ColorDrawable).color)
            assertEquals(48, tabs.paddingBottom)
            assertEquals(0, page.paddingBottom)
        }
    }

    @Test fun practiceLabelUsesTheSettingsHeadingInset() {
        Robolectric.buildActivity(Practice::class.java).setup().use {
            val screen = it.get()
            val heading = screen.window.decorView.descendants().filterIsInstance<TextView>()
                .single { label -> label.text.toString() == "စာရိုက်စမ်းရန်" }
            assertEquals(screen.dp(12), heading.paddingStart)
            assertTrue(heading.isAccessibilityHeading)
        }
    }

    @Test fun galleryChangesTheActualKeyboardWithoutChangingTheApp() {
        Robolectric.buildActivity(Themes::class.java).setup().use {
            val screen = it.get()
            val prefs = Prefs(screen)
            val appColors = screen.colors
            for (name in listOf("Natural Light", "Natural Dark")) {
                screen.window.decorView.clickMaterial(name)
                assertEquals(name, BoardStyle.names[prefs.theme])
                assertEquals(appColors, screen.colors)
                assertTrue(screen.window.decorView.descendants().any { v ->
                    v.contentDescription == "Keyboard preview, $name"
                })
            }
            screen.window.decorView.clickMaterial("Jade")
            assertEquals(1, prefs.theme)
            assertEquals(appColors, screen.colors)
            assertTrue(screen.window.decorView.descendants().any { v ->
                v.contentDescription == "Keyboard preview, Jade"
            })
            it.recreate()
            assertTrue(it.get().window.decorView.descendants().any { v ->
                v.contentDescription == "Keyboard preview, Jade"
            })
        }
    }

    @Test fun practiceTextSurvivesAppearanceRecreationWithoutSavedState() {
        Robolectric.buildActivity(Practice::class.java).setup().use {
            it.get().field.setText("မင်္ဂလာပါ MBoard")
            Prefs(it.get()).set("appearance", 2)
            it.recreate()
            assertTrue(it.get().night)
            assertEquals("မင်္ဂလာပါ MBoard", it.get().field.text.toString())
            assertFalse(it.get().field.isSaveEnabled)
        }
    }

    @Test fun forcingAppNightDoesNotChangeSystemKeysOrReplaceCustomThemes() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = Prefs(app)
        val before = BoardStyle.palette(0, app)
        prefs.set("appearance", 2)
        Robolectric.buildActivity(Practice::class.java).setup().use {
            val screen = it.get()
            assertTrue(screen.night)
            assertEquals(before, BoardStyle.palette(0, screen))
            prefs.set("systemColors", false)
            assertEquals(BoardStyle.palette(0, app.night), BoardStyle.palette(0, screen))
            for (id in BoardStyle.names.indices.drop(1)) {
                assertEquals(BoardStyle.palettes[id], BoardStyle.palette(id, screen))
                assertEquals(BoardStyle.palette(id, false), BoardStyle.palette(id, true))
            }
        }
    }
}
