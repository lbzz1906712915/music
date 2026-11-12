package com.lbzz.music.playback

import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer

/**
 * 进程级均衡器：和播放器一样全进程只挂一个。
 *
 * App 界面重建（重开软件、调试重装）时如果重新 new 一个 Equalizer，
 * 它默认会继承系统上一次的预设，开始响一下再被写成当前预设，听感就是音量突然变大又恢复。
 * 这里按 audio session 复用同一个实例，并且先关着写频段、写完再打开。
 */
object TuningController {

    private var equalizer: Equalizer? = null
    private var sessionId = 0
    private var gainFor: ((freqKhz: Int) -> Int)? = null

    fun apply(session: Int, gains: (freqKhz: Int) -> Int) {
        gainFor = gains
        if (session <= 0 || session == AudioEffect.ERROR) return
        if (session == sessionId && equalizer != null) {
            applyBands()
            return
        }
        sessionId = session
        runCatching { equalizer?.release() }
        equalizer = null
        // 先禁用，等频段写好再启用，避免挂载瞬间按别人的预设响一下
        equalizer = runCatching {
            Equalizer(0, session).apply { enabled = false }
        }.getOrNull()
        applyBands()
        runCatching { equalizer?.enabled = true }
    }

    /** 原声不需要染色：直接释放效果，不挂一个全零的均衡器。 */
    fun release() {
        gainFor = null
        sessionId = 0
        runCatching { equalizer?.release() }
        equalizer = null
    }

    private fun applyBands() {
        val eq = equalizer ?: return
        val gain = gainFor ?: return
        runCatching {
            val range = eq.bandLevelRange
            for (b in 0 until eq.numberOfBands.toInt()) {
                val band = b.toShort()
                val level = gain(eq.getCenterFreq(band) / 1000)
                eq.setBandLevel(band, level.coerceIn(range[0].toInt(), range[1].toInt()).toShort())
            }
        }
    }
}
