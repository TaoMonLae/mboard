package org.eimg.mboard

import android.app.Instrumentation
import org.eimg.mboard.translation.Direction
import org.eimg.mboard.translation.Offline
import org.eimg.mboard.translation.Status
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Opt in on a disposable offline emulator after downloading the base and Thai packs in the UI. */
internal fun Instrumentation.checkDownloadedTranslation() {
    fun result(text: String, direction: Direction?): String {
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
    val source = "ကျေးဇူးတင်ပါတယ်။"
    check(result(source, Direction(false)).contains("thank", true)) { "English output" }
    check(result("Thank you.", Direction(true)).contains("ကျေးဇူး")) { "Burmese output" }
    check(result(source, Direction(false, "th")).any { it in 'ก'..'๛' }) { "Thai output" }
    check(result("ขอบคุณมากสำหรับความช่วยเหลือ", null).any { it in 'က'..'႟' }) { "Thai input" }
}
