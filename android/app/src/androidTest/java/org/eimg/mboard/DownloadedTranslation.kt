package org.eimg.mboard

import android.app.Instrumentation
import org.eimg.mboard.translation.Direction
import org.eimg.mboard.translation.Languages
import org.eimg.mboard.translation.Offline
import org.eimg.mboard.translation.Status
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Opt in on a disposable offline emulator after downloading the base and Thai packs in the UI. */
internal fun Instrumentation.checkDownloadedTranslation() {
    val source = "ကျေးဇူးတင်ပါတယ်။"
    check(result(source, Direction(false)).contains("thank", true)) { "English output" }
    check(result("Thank you.", Direction(true)).contains("ကျေးဇူး")) { "Burmese output" }
    check(result(source, Direction(false, "th")).any { it in 'ก'..'๛' }) { "Thai output" }
    check(result("ขอบคุณมากสำหรับความช่วยเหลือ", null).any { it in 'က'..'႟' }) { "Thai input" }
}

private fun Instrumentation.result(text: String, direction: Direction?): String {
    var outcome: Status? = null
    val done = CountDownLatch(1)
    runOnMainSync {
        Offline.translate(targetContext, text, direction) { status ->
            if (status !is Status.Reading) {
                outcome = status
                done.countDown()
            }
        }
    }
    check(done.await(180, TimeUnit.SECONDS)) { "Translation timed out" }
    val completed = outcome as? Status.Result ?: error((outcome as? Status.Failure)?.message ?: "No translation")
    check(completed.direction == (direction ?: Direction(true, "th"))) { "Language detection" }
    return completed.review.text
}

/** Explicit emulator-only suite. Exercise the real ML Kit stage with synthetic English. */
internal fun Instrumentation.checkJapaneseDraft() {
    check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
    if (!Languages.installed(targetContext, "ja")) {
        val done = CountDownLatch(1)
        Languages.change(targetContext, "ja", false) { done.countDown() }
        check(done.await(120, TimeUnit.SECONDS) && Languages.installed(targetContext, "ja")) {
            "Japanese model unavailable"
        }
    }
    val lines = List(32) { "Please bring the documents to the office tomorrow. Thank you." }
    val translated = Languages.translate(targetContext, lines.joinToString("\n"), "en", "ja") { _, _ -> }
    check(translated.text.lines().size == lines.size && translated.text.lines().all { line ->
        line.any { it in 'ぁ'..'ヿ' } && line.contains("ありがとう")
    }) { "Missing Japanese text" }

    val draft = List(12) { "ကျေးဇူးတင်ပါတယ်။" }.joinToString("\n\n")
    val paragraphs = result(draft, Direction(false, "ja")).split("\n\n")
    check(paragraphs.size == 12 && paragraphs.all { it.contains("ありがとう") }) {
        "Incomplete Burmese to Japanese translation"
    }
}
