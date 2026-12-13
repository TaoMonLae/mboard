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
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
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

    override fun onStart() {
        val result = runCatching {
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
