package com.example.wallchanger.wallpaper

class HourlyRotationScheduler(
    private val setAlarm: (triggerAtElapsedMs: Long) -> Unit,
    private val cancelAlarm: () -> Unit,
    private val elapsedRealtimeMs: () -> Long,
    private val intervalMs: Long = INTERVAL_MS,
) {
    fun arm() {
        setAlarm(elapsedRealtimeMs() + intervalMs)
    }

    fun cancel() {
        cancelAlarm()
    }

    fun sync(enabled: Boolean) {
        if (enabled) arm() else cancel()
    }

    companion object {
        const val INTERVAL_MS = 3_600_000L
    }
}
