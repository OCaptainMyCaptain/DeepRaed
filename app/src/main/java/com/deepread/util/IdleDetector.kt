package com.deepread.util

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IdleDetector @Inject constructor() {

    private val handler = Handler(Looper.getMainLooper())
    private var idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS
    private var onIdle: (() -> Unit)? = null
    private var isActive = false
    private var isPaused = false

    private val idleRunnable = Runnable {
        if (isActive && !isPaused) {
            onIdle?.invoke()
        }
    }

    fun setOnIdleListener(listener: () -> Unit) {
        onIdle = listener
    }

    fun setIdleTimeout(minutes: Int) {
        idleTimeoutMs = minutes * 60 * 1000L
    }

    fun start() {
        isActive = true
        isPaused = false
        resetTimer()
    }

    fun stop() {
        isActive = false
        handler.removeCallbacks(idleRunnable)
    }

    fun pause() {
        isPaused = true
        handler.removeCallbacks(idleRunnable)
    }

    fun resume() {
        isPaused = false
        if (isActive) {
            resetTimer()
        }
    }

    fun resetTimer() {
        handler.removeCallbacks(idleRunnable)
        if (isActive && !isPaused) {
            handler.postDelayed(idleRunnable, idleTimeoutMs)
        }
    }

    fun onTouchEvent(event: MotionEvent) {
        when (event.action) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_MOVE,
            MotionEvent.ACTION_UP -> {
                if (isActive && !isPaused) {
                    resetTimer()
                }
            }
        }
    }

    fun onTtsPaused() {
        // TTS暂停后延迟30秒再启动闲置检测
        handler.removeCallbacks(idleRunnable)
        if (isActive && !isPaused) {
            handler.postDelayed(idleRunnable, TTS_PAUSE_DELAY_MS)
        }
    }

    companion object {
        private const val DEFAULT_IDLE_TIMEOUT_MS = 3 * 60 * 1000L // 3分钟
        private const val TTS_PAUSE_DELAY_MS = 30 * 1000L // 30秒
    }
}
