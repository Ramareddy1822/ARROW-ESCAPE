package com.example.arrowescape.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

class SoundManager(private val context: Context) {

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var vibrationEnabled: Boolean = true

    private val sampleRate = 44100
    private val audioExecutor = Executors.newSingleThreadExecutor()

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    // Pre-synthesized warm, click-free PCM buffers
    private val clickPcm: ShortArray by lazy {
        buildWarmPluck(freqStart = 720.0, freqEnd = 640.0, durationMs = 32, volume = 0.14, decay = 8.0)
    }
    private val escapePcm: ShortArray by lazy {
        buildWarmPluck(freqStart = 523.25, freqEnd = 783.99, durationMs = 110, volume = 0.20, decay = 4.2)
    }
    private val blockedPcm: ShortArray by lazy {
        buildSoftThud(freqStart = 155.0, freqEnd = 92.0, durationMs = 95, volume = 0.18)
    }
    private val completePcm: ShortArray by lazy {
        buildChordArpeggio(
            freqs = doubleArrayOf(523.25, 659.25, 783.99, 1046.50),
            stepMs = 75,
            noteDurationMs = 260,
            volume = 0.18
        )
    }

    fun playButtonClick() {
        if (soundEnabled) playBufferAsync(clickPcm)
        vibrate(12)
    }

    fun playArrowSelect() {
        if (soundEnabled) playBufferAsync(clickPcm)
    }

    fun playArrowEscape() {
        if (soundEnabled) playBufferAsync(escapePcm)
        vibrate(18)
    }

    fun playArrowBlocked() {
        if (soundEnabled) playBufferAsync(blockedPcm)
        vibrate(38)
    }

    fun playLevelComplete() {
        if (soundEnabled) playBufferAsync(completePcm)
        vibratePattern(longArrayOf(0, 25, 45, 35, 45, 50))
    }

    private fun buildWarmPluck(
        freqStart: Double,
        freqEnd: Double,
        durationMs: Int,
        volume: Double,
        decay: Double
    ): ShortArray {
        val numSamples = (sampleRate * durationMs) / 1000
        val pcm = ShortArray(numSamples)
        val attackSamples = (sampleRate * 0.004).toInt().coerceAtLeast(1)
        val releaseSamples = (sampleRate * 0.012).toInt().coerceAtLeast(1)
        var phase = 0.0

        for (i in 0 until numSamples) {
            val t = i.toDouble() / numSamples
            val freq = freqStart + (freqEnd - freqStart) * (t * t)
            phase += 2.0 * PI * freq / sampleRate

            val attackEnv = if (i < attackSamples) 0.5 * (1.0 - cos(PI * i / attackSamples)) else 1.0
            val releaseEnv = if (i > numSamples - releaseSamples) {
                val r = (numSamples - i).toDouble() / releaseSamples
                0.5 * (1.0 - cos(PI * r))
            } else 1.0
            val env = attackEnv * releaseEnv * exp(-decay * t)

            // Warm fundamental + gentle 2nd harmonic
            val wave = 0.82 * sin(phase) + 0.18 * sin(phase * 2.0)
            val sample = (wave * env * volume * Short.MAX_VALUE).toInt()
            pcm[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return pcm
    }

    private fun buildSoftThud(
        freqStart: Double,
        freqEnd: Double,
        durationMs: Int,
        volume: Double
    ): ShortArray {
        val numSamples = (sampleRate * durationMs) / 1000
        val pcm = ShortArray(numSamples)
        val attackSamples = (sampleRate * 0.005).toInt().coerceAtLeast(1)
        val releaseSamples = (sampleRate * 0.020).toInt().coerceAtLeast(1)
        var phase = 0.0

        for (i in 0 until numSamples) {
            val t = i.toDouble() / numSamples
            val freq = freqStart + (freqEnd - freqStart) * t
            phase += 2.0 * PI * freq / sampleRate

            val attackEnv = if (i < attackSamples) 0.5 * (1.0 - cos(PI * i / attackSamples)) else 1.0
            val releaseEnv = if (i > numSamples - releaseSamples) {
                val r = (numSamples - i).toDouble() / releaseSamples
                0.5 * (1.0 - cos(PI * r))
            } else 1.0
            val env = attackEnv * releaseEnv * exp(-5.5 * t)

            val sample = (sin(phase) * env * volume * Short.MAX_VALUE).toInt()
            pcm[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return pcm
    }

    private fun buildChordArpeggio(
        freqs: DoubleArray,
        stepMs: Int,
        noteDurationMs: Int,
        volume: Double
    ): ShortArray {
        val stepSamples = (sampleRate * stepMs) / 1000
        val noteSamples = (sampleRate * noteDurationMs) / 1000
        val totalSamples = (freqs.size - 1) * stepSamples + noteSamples
        val mix = DoubleArray(totalSamples)
        val attackSamples = (sampleRate * 0.006).toInt().coerceAtLeast(1)

        for (n in freqs.indices) {
            val offset = n * stepSamples
            val f = freqs[n]
            for (i in 0 until noteSamples) {
                val t = i.toDouble() / noteSamples
                val attack = if (i < attackSamples) 0.5 * (1.0 - cos(PI * i / attackSamples)) else 1.0
                val env = attack * exp(-4.2 * t)
                val phase = 2.0 * PI * f * i / sampleRate
                val wave = 0.80 * sin(phase) + 0.15 * sin(phase * 2.0) + 0.05 * sin(phase * 3.0)
                mix[offset + i] += wave * env * volume
            }
        }

        return ShortArray(totalSamples) { idx ->
            val v = (mix[idx].coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt()
            v.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun playBufferAsync(pcm: ShortArray) {
        audioExecutor.execute {
            try {
                val byteSize = pcm.size * 2
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(minBuf, byteSize))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.play()
                val durationMs = (pcm.size * 1000L) / sampleRate
                Thread.sleep(durationMs + 20L)
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun vibrate(ms: Long) {
        if (!vibrationEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(ms)
            }
        } catch (_: Exception) {
        }
    }

    private fun vibratePattern(pattern: LongArray) {
        if (!vibrationEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(pattern, -1)
            }
        } catch (_: Exception) {
        }
    }

    fun release() {
        audioExecutor.shutdownNow()
    }
}
