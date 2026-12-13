package io.github.marckuku.listentime.core.media

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns audiobook sleep-timer countdowns and "pause at episode end" state independently from the player state machine.
 */
internal class SleepTimerController(
    private val readMinutes: () -> Int,
    private val saveMinutes: (Int) -> Unit,
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = SystemClock::elapsedRealtime,
    private val onExpire: () -> Unit,
) {
    private val mutableState = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = mutableState.asStateFlow()
    val atEpisodeEnd: Boolean get() = mutableState.value.atEpisodeEnd

    private var countdownJob: Job? = null

    fun start(minutes: Int) {
        saveMinutes(minutes)
        cancel()
        val deadline = clockMs() + minutes * 60_000L
        countdownJob = scope.launch {
            while (true) {
                val remaining = deadline - clockMs()
                if (remaining <= 0) break
                mutableState.value = SleepTimerState(remainingMs = (remaining + 999) / 1000 * 1000)
                delay(minOf(remaining, 1_000L))
            }
            countdownJob = null
            mutableState.value = SleepTimerState()
            onExpire()
        }
    }

    fun lastMinutes(): Int = readMinutes()

    fun stopAtEpisodeEnd() {
        cancel()
        mutableState.value = SleepTimerState(atEpisodeEnd = true)
    }

    /** Clears the "stop at episode end" flag when an episode finishes naturally, returning true if it was active. */
    fun consumeEpisodeEnd(): Boolean {
        if (!mutableState.value.atEpisodeEnd) return false
        cancel()
        return true
    }

    fun cancel() {
        countdownJob?.cancel()
        countdownJob = null
        if (mutableState.value.active) mutableState.value = SleepTimerState()
    }
}
