package com.magicchess.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.magicchess.arena.Sfx
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Synthesized battle sounds, so the app ships no audio assets. */
class SoundFx {
    var enabled = true
    private val rate = 22050
    private val tracks = HashMap<Sfx, AudioTrack>()

    init {
        try {
            tracks[Sfx.MOVE] = build(stoneGrind())
            tracks[Sfx.STOMP] = build(stomp())
            tracks[Sfx.SWING] = build(whoosh())
            tracks[Sfx.SHATTER] = build(shatter())
            tracks[Sfx.BOLT] = build(bolt())
            tracks[Sfx.CHECK] = build(chime(floatArrayOf(659f, 988f), 0.6f))
            tracks[Sfx.VICTORY] = build(chime(floatArrayOf(523f, 659f, 784f, 1047f, 1319f), 1.6f, 0.6f))
            tracks[Sfx.SELECT] = build(chime(floatArrayOf(1568f), 0.12f, 0.15f))
            tracks[Sfx.TRANSFORM] = build(chime(floatArrayOf(784f, 1175f, 1568f, 2093f), 1.0f, 0.4f))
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

    fun play(fx: Sfx) {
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
        for (v in buf) if (abs(v) > peak) peak = abs(v)
        return ShortArray(buf.size) { (buf[it] / peak * gain * Short.MAX_VALUE).toInt().toShort() }
    }

    private fun noise() = Random.nextFloat() * 2 - 1

    /** Heavy stone sliding over stone. */
    private fun stoneGrind(): ShortArray {
        val n = (rate * 0.55).toInt()
        val b = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            lp += (noise() - lp) * 0.08f
            val env = (t / 0.06f).coerceAtMost(1f) * exp(-t * 3.5f)
            val rumble = sin(2 * PI * 55 * t).toFloat() * 0.4f
            b[i] = (lp * 3f + rumble * (0.5f + 0.5f * sin(2 * PI * 9 * t).toFloat())) * env
        }
        return toPcm(b, 0.45f)
    }

    private fun stomp(): ShortArray {
        val n = (rate * 0.4).toInt()
        val b = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            b[i] = sin(2 * PI * (70 - 30 * t) * t).toFloat() * exp(-t * 10f) + noise() * 0.4f * exp(-t * 40f)
        }
        return toPcm(b, 0.7f)
    }

    private fun whoosh(): ShortArray {
        val n = (rate * 0.3).toInt()
        val b = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val k = 0.03f + 0.3f * (t / 0.3f)
            lp += (noise() - lp) * k
            val env = sin(PI * t / 0.3).toFloat()
            b[i] = lp * env * env
        }
        return toPcm(b, 0.5f)
    }

    private fun shatter(): ShortArray {
        val n = (rate * 1.1).toInt()
        val b = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val crack = noise() * exp(-t * 9f)
            lp += (noise() - lp) * 0.05f
            val rubble = lp * 2.5f * exp(-t * 2.5f) * (0.6f + 0.4f * (if (Random.nextFloat() < 0.002f) 3f else 1f))
            val boom = sin(2 * PI * (80 - 45 * t) * t).toFloat() * exp(-t * 4.5f)
            val chips = if (Random.nextFloat() < 0.004f * exp(-t * 2f)) noise() * 2f else 0f
            b[i] = crack * 0.7f + rubble + boom * 0.9f + chips
        }
        return toPcm(b, 0.85f)
    }

    private fun bolt(): ShortArray {
        val n = (rate * 0.6).toInt()
        val b = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val f = 300 + 1400 * t + 80 * sin(2 * PI * 30 * t)
            phase += 2 * PI * f / rate
            b[i] = (sin(phase).toFloat() * 0.6f + noise() * 0.3f) * exp(-t * 3f) * (t / 0.03f).coerceAtMost(1f)
        }
        return toPcm(b, 0.5f)
    }

    private fun chime(freqs: FloatArray, dur: Float, gain: Float = 0.5f): ShortArray {
        val n = (rate * dur).toInt()
        val b = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            var v = 0f
            freqs.forEachIndexed { k, f ->
                val start = k * 0.09f
                if (t >= start) {
                    val tt = t - start
                    v += (sin(2 * PI * f * tt).toFloat() + 0.3f * sin(2 * PI * f * 2.01 * tt).toFloat()) * exp(-tt * 6f)
                }
            }
            b[i] = v
        }
        return toPcm(b, gain)
    }
}
