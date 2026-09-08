package com.example.wallchanger.wallpaper

class HourlyRotationScheduler(
    private val setAlarm: (triggerAtElapsedMs: Long) -> Unit,
    private val cancelAlarm: () -> Unit,
    private val elapsedRealtimeMs: () -> Long,
) {
    fun arm(intervalMs: Long) {
        setAlarm(elapsedRealtimeMs() + intervalMs)
    }

    fun cancel() {
        cancelAlarm()
    }

    fun sync(intervalMs: Long) {
        if (intervalMs > 0L) arm(intervalMs) else cancel()
    }

    companion object {
        const val INTERVAL_MS = 3_600_000L
    }
}
