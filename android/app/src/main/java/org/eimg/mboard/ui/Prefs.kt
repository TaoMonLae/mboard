package org.eimg.mboard.ui

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import org.eimg.mboard.engine.Caps

internal class Prefs(context: Context) {
    val data = context.applicationContext.getSharedPreferences("keyboard", Context.MODE_PRIVATE)
    fun flag(key: String, fallback: Boolean = false) = data.getBoolean(key, fallback)
    fun choice(key: String, fallback: Int, count: Int) =
        data.getInt(key, fallback).coerceIn(0, count - 1)
    fun set(key: String, value: Boolean) = data.edit().putBoolean(key, value).apply()
    fun set(key: String, value: Int) = data.edit().putInt(key, value).apply()

    var myanmar: Boolean
        get() = flag("my", true)
        set(value) = set("my", value)
    val theme get() = choice("theme", 0, BoardStyle.names.size)
    val focus get() = choice("focus", 50, 101)
    val caps get() = Caps.entries[choice("caps", 1, Caps.entries.size)]
    val correctAA get() = flag("correctAA")
    val spacing get() = flag("spacing", true)
    val doubleSpace get() = flag("doubleSpace", true)
    val alternates get() = choice("alternates", 0, 3)
    val numbers get() = flag("numbers")
    val hints get() = flag("hints")
    val taller get() = flag("taller")
    val small get() = flag("small")
    val hold get() = listOf(210L, 335L, 500L)[choice("hold", 1, 3)]
    fun hapticEffect(alternate: Boolean, maxApi: Int = Int.MAX_VALUE): Int? {
        when (choice("haptic", 0, 3)) {
            0 -> return null
            1 -> if (!alternate) return null
        }
        // Request the system's keyboard tick. The device controls the actual intensity.
        return if (Build.VERSION.SDK_INT >= 27 && maxApi >= 27 && choice("hapticStrength", 0, 2) == 0)
            HapticFeedbackConstants.KEYBOARD_RELEASE
        else HapticFeedbackConstants.KEYBOARD_TAP
    }
    val sound get() = flag("sound")
    val suggest get() = flag("suggest", true)
    val autoReplace get() = flag("autoReplace")
    val learn get() = suggest && flag("learn")
}
