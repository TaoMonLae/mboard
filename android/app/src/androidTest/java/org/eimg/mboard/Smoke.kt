package org.eimg.mboard

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager

/** Run only on a disposable test image with MBoard already selected. */
class Smoke : Instrumentation() {
    private var suite: String? = null
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        suite = arguments?.getString("suite")
        start()
    }

    private fun awaitResult(step: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 90000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(80)
        }
        error(step)
    }

    private fun tap(key: String) {
        awaitResult("Missing key $key") {
            val root = uiAutomation.windows.firstOrNull {
                it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
            }?.root ?: return@awaitResult false
            root.findAccessibilityNodeInfosByText(key).firstOrNull {
                it.packageName == targetContext.packageName && it.contentDescription?.toString() == key
            }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        waitForIdleSync()
    }

    /** Public upstream fixture only. Never record or inspect microphone input. */
    private fun publicSpeechSample() {
        val file = targetContext.cacheDir.resolve("mboard-public.pcm")
        check(file.length() in 14400L..640000L)
        val bytes = file.readBytes()
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        check(hash == "74131804532253ad05a169dc48eb911cd060dd0d76215a352a92c5ddb1d54ce4")
        val data = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val audio = java.nio.ByteBuffer.allocateDirect(bytes.size * 2)
            .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
        while (data.hasRemaining()) audio.put(data.get() / 32768f)
        audio.flip()
        val text = org.eimg.mboard.speech.Freococo.recognize(targetContext, audio,
            org.eimg.mboard.speech.SpeechStop())
        check(text == "စစ်ကောင်စီအတွက်လေယာဉ်ဆီရောင်းချဖြန့်ဖြူးပေးနေတဲ့လူ") {
            "Public recording transcript differed from host reference"
        }
    }

    /** Use a fresh, separately verified model directory. No user notes or model files. */
    private fun translations() {
        val dir = targetContext.cacheDir
        val pack = org.eimg.mboard.translation.ModelPack(dir.resolve("translation-fixture"))
        try {
            dir.resolve("mboard-public.zip").inputStream().use {
                pack.unpack(it, org.eimg.mboard.translation.ModelPack.Work(pack.size))
            }
            check(pack.present()) { "Model import" }
            org.eimg.mboard.translation.Decoder(pack.folder, java.util.concurrent.atomic.AtomicBoolean()).use { d ->
                val en = org.eimg.mboard.translation.Passage.translate("ကျေးဇူးတင်ပါတယ်။", false, d)
                check(!en.uncertain && en.text.contains("thank", true)) { "Burmese to English" }
                val my = org.eimg.mboard.translation.Passage.translate("Thank you.", true, d)
                check(!my.uncertain && my.text.contains("ကျေးဇူး")) { "English to Burmese" }
            }
        } finally {
            pack.remove()
        }
    }

    override fun onStart() {
        val result = runCatching {
            if (suite == "translation") {
                translations()
                return@runCatching
            }
            if (suite == "speech") {
                publicSpeechSample()
                return@runCatching
            }
            uiAutomation.serviceInfo = uiAutomation.serviceInfo.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
            val activity = startActivitySync(Intent(targetContext, Practice::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as Practice
            try {
                awaitResult("Practice window") { activity.hasWindowFocus() }
                runOnMainSync {
                    activity.field.requestFocus()
                    activity.getSystemService(InputMethodManager::class.java)
                        .showSoftInput(activity.field, 0)
                }
                fun expect(value: String) = awaitResult("Practice mismatch") {
                    var matches = false
                    runOnMainSync { matches = activity.field.text.toString() == value }
                    matches
                }
                tap("ေ")
                expect("\u200Cေ")
                tap("က")
                expect("ကေ")
                tap("Delete")
                expect("က")
                tap("abc")
                tap("Space")
                tap("a")
                expect("က a")
                runOnMainSync { activity.field.setSelection(0, 1) }
                tap("b")
                expect("b a")
                tap("ကခ")
                tap("ခ")
                expect("b ခ a")
            } finally {
                runOnMainSync { activity.finish() }
            }
        }
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply {
            putString("smoke", result.exceptionOrNull()?.message ?: if (result.isSuccess) "PASS" else "FAIL")
        })
    }
}
