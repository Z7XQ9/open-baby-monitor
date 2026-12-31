package io.github.z7xq9.openbabymonitor

// Standalone deterministic JVM test, no Android framework or test dependencies.
// See android/README.md for the kotlinc command.
fun main() {
    val detector = NoiseDetector()
    val silence = ByteArray(3200)
    val loud = ByteArray(3200) { i -> if (i % 2 == 0) 0 else 64 }
    val threshold = -35
    check(!detector.isListening(0))
    repeat(4) { i ->
        check(!detector.accept(loud, threshold, i * 100L))
        check(!detector.isListening(i * 100L))
    }
    check(detector.accept(loud, threshold, 400))
    check(detector.isListening(400))
    check(!detector.accept(loud, threshold, 500))
    repeat(10) { i -> check(!detector.accept(silence, threshold, 600 + i * 100L)) }
    check(detector.isListening(10_499))
    check(!detector.isListening(10_500))
    // A second episode within the notification cooldown still opens audio.
    repeat(5) { i -> check(!detector.accept(loud, threshold, 11_000 + i * 100L)) }
    check(detector.isListening(11_400))
    detector.resetEpisode()
    check(!detector.isListening(11_401))
    repeat(5) { i -> detector.accept(loud, threshold, 20_000 + i * 100L) }
    check(detector.isListening(20_400))
    check(!detector.accept(silence, -25, 20_500))
    check(!detector.isListening(20_500))
    println("NoiseDetector checks passed")
}
