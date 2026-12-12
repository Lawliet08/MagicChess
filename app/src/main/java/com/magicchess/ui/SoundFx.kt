package com.magicchess.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Small synthesized sound effects so the app needs no audio assets. */
class SoundFx {
    enum class Fx { MOVE, CAPTURE, CHECK, VICTORY, SELECT }

    var enabled = true
    private val rate = 22050
    private val tracks = HashMap<Fx, AudioTrack>()

    init {
        try {
            tracks[Fx.MOVE] = build(stoneThunk())
            tracks[Fx.CAPTURE] = build(shatter())
            tracks[Fx.CHECK] = build(chime(floatArrayOf(659f, 988f), 0.55f))
            tracks[Fx.VICTORY] = build(arpeggio())
            tracks[Fx.SELECT] = build(chime(floatArrayOf(1568f), 0.12f, 0.18f))
        } catch (_: Throwable) {
            // Audio unavailable: stay silent.
        }
    }

    private fun build(samples: ShortArray): AudioTrack {
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        track.write(samples, 0, samples.size)
        return track
    }

    fun play(fx: Fx) {
        if (!enabled) return
        val t = tracks[fx] ?: return
        try {
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop()
            t.reloadStaticData()
            t.play()
        } catch (_: Throwable) {
        }
    }

    fun release() {
        tracks.values.forEach { runCatching { it.release() } }
        tracks.clear()
    }

    private fun toPcm(buf: FloatArray, gain: Float): ShortArray {
        var peak = 0.0001f
        for (v in buf) if (kotlin.math.abs(v) > peak) peak = kotlin.math.abs(v)
        return ShortArray(buf.size) { (buf[it] / peak * gain * Short.MAX_VALUE).toInt().toShort() }
    }

    private fun stoneThunk(): ShortArray {
        val n = (rate * 0.18).toInt()
        val b = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val env = exp(-t * 28f)
            b[i] = (sin(2 * PI * 140 * t).toFloat() * 0.8f + sin(2 * PI * 310 * t).toFloat() * 0.3f +
                (Random.nextFloat() * 2 - 1) * 0.35f * exp(-t * 80f)) * env
        }
        return toPcm(b, 0.55f)
    }

    private fun shatter(): ShortArray {
        val n = (rate * 0.7).toInt()
        val b = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val crack = (Random.nextFloat() * 2 - 1) * exp(-t * 14f)
            val boom = sin(2 * PI * (90 - 40 * t) * t).toFloat() * exp(-t * 6f)
            // descending sparkle
            val f = 2400 - 1600 * t
            val sparkle = sin(2 * PI * f * t).toFloat() * 0.25f * exp(-t * 4f)
            b[i] = crack * 0.6f + boom * 0.8f + sparkle
        }
        return toPcm(b, 0.7f)
    }

    private fun chime(freqs: FloatArray, dur: Float, gain: Float = 0.5f): ShortArray {
        val n = (rate * dur).toInt()
        val b = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            var v = 0f
            freqs.forEachIndexed { k, f ->
                val start = k * 0.08f
                if (t >= start) {
                    val tt = t - start
                    v += (sin(2 * PI * f * tt).toFloat() + 0.3f * sin(2 * PI * f * 2.01 * tt).toFloat()) * exp(-tt * 7f)
                }
            }
            b[i] = v
        }
        return toPcm(b, gain)
    }

    private fun arpeggio(): ShortArray =
        chime(floatArrayOf(523f, 659f, 784f, 1047f, 1319f), 1.4f, 0.55f)
}
