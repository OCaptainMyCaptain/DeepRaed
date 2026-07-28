package com.deepread.util

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Timer
import java.util.TimerTask
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReadingTimer @Inject constructor() : DefaultLifecycleObserver {

    private var startTime: Long = 0
    private var elapsedSeconds: Int = 0
    private var isRunning = false
    private var timer: Timer? = null
    private var onTick: ((Int) -> Unit)? = null
    private var onPauseSave: ((Int) -> Unit)? = null

    val currentDate: String
        get() = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    fun setOnTickListener(listener: (Int) -> Unit) {
        onTick = listener
    }

    fun setOnPauseSaveListener(listener: (Int) -> Unit) {
        onPauseSave = listener
    }

    fun start() {
        if (!isRunning) {
            startTime = System.currentTimeMillis()
            isRunning = true
            startTimer()
        }
    }

    fun pause() {
        if (isRunning) {
            val seconds = ((System.currentTimeMillis() - startTime) / 1000).toInt()
            elapsedSeconds += seconds
            isRunning = false
            stopTimer()
            // 每次暂停时保存时长
            if (elapsedSeconds > 0) {
                onPauseSave?.invoke(elapsedSeconds)
                elapsedSeconds = 0
            }
        }
    }

    fun reset() {
        elapsedSeconds = 0
        isRunning = false
        startTime = 0
        stopTimer()
    }

    fun getElapsedSeconds(): Int {
        return if (isRunning) {
            elapsedSeconds + ((System.currentTimeMillis() - startTime) / 1000).toInt()
        } else {
            elapsedSeconds
        }
    }

    private fun startTimer() {
        timer = Timer()
        timer?.scheduleAtFixedRate(object : TimerTask() {
            override fun run() {
                onTick?.invoke(getElapsedSeconds())
            }
        }, 1000, 1000)
    }

    private fun stopTimer() {
        timer?.cancel()
        timer = null
    }

    override fun onResume(owner: LifecycleOwner) {
        start()
    }

    override fun onPause(owner: LifecycleOwner) {
        pause()
    }
}
