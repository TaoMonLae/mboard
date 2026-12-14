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
    val appearance get() = choice("appearance", 0, 3)
    val systemColors get() = Build.VERSION.SDK_INT >= 31 && flag("systemColors", true)
    val theme get() = choice("theme", 0, BoardStyle.names.size)
    val focus get() = choice("focus", 50, 101)
    val caps get() = Caps.entries[choice("caps", Caps.MIXED.ordinal, Caps.entries.size)]
    var englishEnabled: Boolean
        get() = flag("englishEnabled", true)
        set(value) {
            data.edit().apply {
                putBoolean("englishEnabled", value)
                if (!value) putBoolean("my", true)
            }.apply()
        }
    val correctAA get() = flag("correctAA")
    val spacing get() = flag("spacing", true)
    val doubleSpace get() = flag("doubleSpace", true)
    val alternates get() = choice("alternates", 0, 3)
    val numbers get() = flag("numbers")
    val hints get() = flag("hints")
    val taller get() = flag("taller")
    val small get() = flag("small")
    val holdIndex get() = choice("hold", 0, 3)
    val hold get() = listOf(210L, 335L, 500L)[holdIndex]
    val hapticMode get() = choice("haptic", 2, 3)
    val hapticStrength get() = choice("hapticStrength", 0, 2)
    fun hapticEffect(alternate: Boolean, maxApi: Int = Int.MAX_VALUE): Int? {
        when (hapticMode) {
            0 -> return null
            1 -> if (!alternate) return null
        }
        // Request the system's keyboard tick. The device controls the actual intensity.
        return if (Build.VERSION.SDK_INT >= 27 && maxApi >= 27 && hapticStrength == 0)
            HapticFeedbackConstants.KEYBOARD_RELEASE
        else HapticFeedbackConstants.KEYBOARD_TAP
    }
    var keyboardDictation: Boolean
        get() = flag("voice", true)
        set(value) = set("voice", value)
    val sound get() = flag("sound")
    var showTranslation: Boolean
        get() = flag("showTranslation", true)
        set(value) = set("showTranslation", value)
    var autoSaveTranslations: Boolean
        get() = flag("autoSaveTranslations")
        set(value) = set("autoSaveTranslations", value)
    val suggest get() = flag("suggest", true)
    val autoReplace get() = flag("autoReplace")
    val learn get() = suggest && flag("learn")
}
