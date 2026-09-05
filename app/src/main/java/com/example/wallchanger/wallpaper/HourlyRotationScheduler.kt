package com.example.wallchanger.wallpaper

class HourlyRotationScheduler(
    private val postDelayed: (Runnable, Long) -> Unit,
    private val removeCallbacks: (Runnable) -> Unit,
    private val onDue: () -> Unit,
    private val intervalMs: Long = INTERVAL_MS,
) {
    private val tick = Runnable { onDue() }

    fun arm() {
        removeCallbacks(tick)
        postDelayed(tick, intervalMs)
    }

    fun cancel() {
        removeCallbacks(tick)
    }

    companion object {
        const val INTERVAL_MS = 3_600_000L
    }
}
