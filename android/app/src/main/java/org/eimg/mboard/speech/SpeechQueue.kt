package org.eimg.mboard.speech

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal typealias Sentence = List<ShortArray>

/** Single producer, single player. Queue and replay share immutable PCM windows. */
internal class SpeechQueue(val text: String, private val fast: Boolean, replay: List<Sentence>? = null) {
    val cancelled = AtomicBoolean()
    private val play = CountDownLatch(1)
    val started get() = play.count == 0L
    private val sentences = LinkedBlockingQueue<Sentence>(if (fast) Int.MAX_VALUE else 3)
    private val space = if (fast && replay == null) Semaphore(60 * RATE) else null

    // Playback offsets belong to the main thread.
    var windowIndex = 0
    var offset = 0
    var written = 0L
    @Volatile var finished = false
        private set
    @Volatile private var generated = 0
    @Volatile private var firstCost = 1.0
    private var recording = if (fast && replay == null) mutableListOf<Sentence>() else null
    private var pending = mutableListOf<ShortArray>()
    private var pendingSamples = 0

    init {
        if (replay != null) {
            sentences.addAll(replay)
            finished = true
        }
    }

    fun start() = play.countDown()

    fun cancel() {
        cancelled.set(true)
        play.countDown()
    }

    fun peek(): Sentence? = sentences.peek()

    fun consumed() {
        val sentence = sentences.remove()
        space?.release(sentence.sumOf { it.size })
    }

    fun ready(speed: Float): Boolean {
        if (!started || peek() == null) return false
        if (finished || sentences.remainingCapacity() == 0) return true
        // A fast renderer can start after one window. Keep the established
        // two-window head start on slower devices or at a higher playback rate.
        val seconds = if (fast && firstCost * speed < 0.60) 2.2 else 4.4
        return generated >= RATE * seconds * speed
    }

    // Only the worker appends. Preview stops at the first safe boundary.
    fun append(samples: ShortArray, phraseEnd: Boolean, sentenceEnd: Boolean, elapsedMillis: Long) {
        check(!cancelled.get())
        pending.add(samples)
        pendingSamples += samples.size
        generated += samples.size
        if (!sentenceEnd && !(phraseEnd && pendingSamples >= 12 * RATE) && pendingSamples < 20 * RATE) return
        if (generated == pendingSamples) firstCost = elapsedMillis * 24.0 / generated
        if (generated > MAX_CACHE_SAMPLES) recording = null
        recording?.add(pending)
        if (space != null) {
            while (!space.tryAcquire(pendingSamples, 50, TimeUnit.MILLISECONDS)) check(!cancelled.get())
        }
        while (!sentences.offer(pending, 50, TimeUnit.MILLISECONDS)) check(!cancelled.get())
        pending = mutableListOf()
        pendingSamples = 0
        play.await()
        check(!cancelled.get())
    }

    fun finish() {
        check(pending.isEmpty())
        finished = true
    }

    // The volatile completion flag publishes the list to the player.
    fun recorded(): List<Sentence>? = if (finished) recording else null

    companion object {
        private const val RATE = 24000
        private const val MAX_CACHE_SAMPLES = 10 * 1024 * 1024 / 2
    }
}
