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
            tracks[Sfx.CLANG] = build(clang())
            tracks[Sfx.CHECK] = build(chime(floatArrayOf(659f, 988f), 0.6f))
            tracks[Sfx.VICTORY] = build(chime(floatArrayOf(523f, 659f, 784f, 1047f, 1319f), 1.6f, 0.6f))
            tracks[Sfx.SELECT] = build(chime(floatArrayOf(1568f), 0.12f, 0.15f))
            tracks[Sfx.TRANSFORM] = build(chime(floatArrayOf(784f, 1175f, 1568f, 2093f), 1.0f, 0.4f))
            tracks[Sfx.STEP] = build(step())
            tracks[Sfx.IMPACT] = build(impact())
            tracks[Sfx.CRACK] = build(crackle())
            tracks[Sfx.CRUMBLE] = build(crumble())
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

    /** Weapon meeting a guard: a sharp knock with a short, slightly detuned ring. */
    private fun clang(): ShortArray {
        val n = (rate * 0.45).toInt()
        val b = FloatArray(n)
        val partials = floatArrayOf(1180f, 1730f, 2470f, 3390f)
        val decay = floatArrayOf(11f, 15f, 21f, 28f)
        val amp = floatArrayOf(0.5f, 0.38f, 0.26f, 0.16f)
        var hp = 0f
        var prev = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val x = noise()
            hp = 0.7f * (hp + x - prev)
            prev = x
            var ring = 0f
            for (k in partials.indices) ring += sin(2 * PI * partials[k] * t).toFloat() * amp[k] * exp(-t * decay[k])
            val knock = sin(2 * PI * 210 * t).toFloat() * exp(-t * 45f)
            b[i] = hp * exp(-t * 120f) * 1.2f + ring + knock * 0.6f
        }
        return toPcm(b, 0.55f)
    }

    /** A stone foot set down on stone: a dull knock with a little grit. */
    private fun step(): ShortArray {
        val n = (rate * 0.18).toInt()
        val b = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            lp += (noise() - lp) * 0.25f
            b[i] = sin(2 * PI * (95 - 120 * t) * t).toFloat() * exp(-t * 32f) + lp * 0.5f * exp(-t * 45f)
        }
        return toPcm(b, 0.28f)
    }

    /** The blow landing: a hard transient over a deep thump. */
    private fun impact(): ShortArray {
        val n = (rate * 0.5).toInt()
        val b = FloatArray(n)
        var hp = 0f
        var prev = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val x = noise()
            hp = 0.85f * (hp + x - prev)
            prev = x
            val thump = sin(2 * PI * (62 - 50 * t) * t).toFloat() * exp(-t * 9f)
            b[i] = hp * 1.4f * exp(-t * 60f) + thump * 1.1f + noise() * 0.25f * exp(-t * 14f)
        }
        return toPcm(b, 0.9f)
    }

    /** Stone splitting: a spray of tiny sharp clicks. */
    private fun crackle(): ShortArray {
        val n = (rate * 0.42).toInt()
        val b = FloatArray(n)
        var click = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val density = 0.02f * (0.4f + t / 0.42f)
            if (Random.nextFloat() < density) click = (Random.nextFloat() * 0.8f + 0.2f) * (if (Random.nextBoolean()) 1f else -1f)
            click *= 0.82f
            b[i] = click * (0.6f + noise() * 0.4f) + noise() * 0.05f
        }
        return toPcm(b, 0.55f)
    }

    /** Gravel and broken chunks settling. */
    private fun crumble(): ShortArray {
        val n = (rate * 1.3).toInt()
        val b = FloatArray(n)
        var click = 0f
        var lp = 0f
        var body = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            val density = 0.012f * exp(-t * 2.4f)
            if (Random.nextFloat() < density) {
                click = (Random.nextFloat() * 0.9f + 0.1f) * (if (Random.nextBoolean()) 1f else -1f)
                if (Random.nextFloat() < 0.15f) body = 1f
            }
            click *= 0.9f
            body *= 0.9985f
            lp += (noise() - lp) * 0.06f
            b[i] = click + lp * 1.2f * exp(-t * 3f) + sin(2 * PI * 85 * t).toFloat() * body * 0.25f * exp(-t * 2f)
        }
        return toPcm(b, 0.6f)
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
