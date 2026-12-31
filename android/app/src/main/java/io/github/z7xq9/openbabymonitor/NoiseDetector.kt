package io.github.z7xq9.openbabymonitor

import kotlin.math.log10

internal const val NOISE_ONLY_PREF = "parent_noise_only"
internal const val NOISE_THRESHOLD_PREF = "parent_noise_threshold_dbfs"
internal const val NOISE_DEFAULT = -35
internal const val NOISE_MIN = -55
internal const val NOISE_MAX = -15

// Parent-side detector. Input is a complete authenticated 100 ms PCM batch.
// No audio is retained, no network side effects, no classifier claims.
// dBFS is relative to digital full scale, not a calibrated sound pressure level.
internal class NoiseDetector {
    private var loud = 0
    private var quiet = 0
    private var episode = false
    private var thresholdBefore: Int? = null
    private var lastAlert: Long? = null
    private var listenUntil: Long = 0L

    // Notification cooldown and playback are independent: a new loud
    // episode may open listening even if its notification is suppressed.
    fun isListening(now: Long): Boolean = now < listenUntil

    fun resetEpisode() {
        loud = 0
        quiet = 0
        episode = false
        thresholdBefore = null
        listenUntil = 0L
    }

    fun accept(pcm: ByteArray, threshold: Int, now: Long): Boolean {
        require(pcm.size == 3200 && threshold in NOISE_MIN..NOISE_MAX)
        if (thresholdBefore != threshold) {
            resetEpisode()
            thresholdBefore = threshold
        }
        var sum = 0.0
        for (i in pcm.indices step 2) {
            val value = ((pcm[i].toInt() and 255) or (pcm[i + 1].toInt() shl 8)).toShort().toDouble() / 32768.0
            sum += value * value
        }
        val level = 10.0 * log10((sum / (pcm.size / 2)).coerceAtLeast(1e-12))
        if (episode) {
            if (level >= threshold - 4) listenUntil = now + 10_000L
            quiet = if (level < threshold - 4) quiet + 1 else 0
            if (quiet >= 10) {
                episode = false
                quiet = 0
                loud = 0
            }
            return false
        }
        loud = if (level >= threshold) loud + 1 else 0
        if (loud < 5) return false
        loud = 0
        episode = true
        listenUntil = now + 10_000L
        val last = lastAlert
        if (last != null && now - last < 15_000L) return false
        lastAlert = now
        return true
    }
}
