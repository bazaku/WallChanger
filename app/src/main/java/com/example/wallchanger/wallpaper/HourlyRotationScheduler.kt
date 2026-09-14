package com.example.wallchanger.wallpaper

class HourlyRotationScheduler(
    private val setAlarm: (triggerAtElapsedMs: Long) -> Unit,
    private val cancelAlarm: () -> Unit,
    private val elapsedRealtimeMs: () -> Long,
) {
    private var timerRotationWhileLocked = false

    fun arm(intervalMs: Long) {
        setAlarm(elapsedRealtimeMs() + intervalMs)
    }

    fun cancel() {
        cancelAlarm()
    }

    fun sync(intervalMs: Long) {
        if (intervalMs > 0L) arm(intervalMs) else cancel()
    }

    fun recordTimerRotation(deviceLocked: Boolean) {
        if (deviceLocked) timerRotationWhileLocked = true
    }

    fun consumeUnlockSkip(): Boolean {
        val shouldSkip = timerRotationWhileLocked
        timerRotationWhileLocked = false
        return shouldSkip
    }

    companion object {
        const val INTERVAL_MS = 3_600_000L
    }
}
