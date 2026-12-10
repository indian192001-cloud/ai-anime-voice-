package com.animevoice.ai

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** A finished piece of audio: 16-bit mono PCM. */
class GeneratedClip(
    val pcm: ShortArray,
    val sampleRate: Int,
    val voiceId: String,
    val voiceName: String,
    val textPreview: String,
) {
    val durationSeconds: Float get() = pcm.size.toFloat() / sampleRate
}

object Pcm {
    /**
     * Resamples by [factor] using Catmull-Rom interpolation. factor > 1 reads faster, i.e. output is
     * shorter and higher pitched; factor < 1 is longer and lower pitched.
     */
    fun resample(input: FloatArray, factor: Float): FloatArray {
        if (abs(factor - 1f) < 0.001f || input.size < 4) return input
        val n = input.size
        val outLen = (n / factor).toInt()
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            val pos = i.toDouble() * factor
            val idx = pos.toInt()
            val t = (pos - idx).toFloat()
            val p0 = input[(idx - 1).coerceAtLeast(0)]
            val p1 = input[idx.coerceAtMost(n - 1)]
            val p2 = input[(idx + 1).coerceAtMost(n - 1)]
            val p3 = input[(idx + 2).coerceAtMost(n - 1)]
            out[i] = p1 + 0.5f * t * ((p2 - p0) + t * ((2f * p0 - 5f * p1 + 4f * p2 - p3) + t * (3f * (p1 - p2) + p3 - p0)))
        }
        return out
    }

    /** Converts float samples in [-1, 1] to 16-bit PCM, with peak limiting and tiny fades to avoid clicks. */
    fun toPcm16(samples: FloatArray, sampleRate: Int): ShortArray {
        var peak = 0f
        for (s in samples) peak = max(peak, abs(s))
        val gain = if (peak > 0.98f) 0.98f / peak else 1f
        val fade = (sampleRate * 0.008f).toInt().coerceAtMost(samples.size / 2)
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            var g = gain
            if (i < fade) g *= i.toFloat() / fade
            else if (i >= samples.size - fade) g *= (samples.size - 1 - i).toFloat() / fade
            out[i] = (samples[i] * g * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }
}

object WavWriter {
    /** Writes a standard 16-bit mono PCM RIFF/WAVE stream. */
    fun write(out: OutputStream, pcm: ShortArray, sampleRate: Int) {
        val dataBytes = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataBytes)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1.toShort())            // PCM
        header.putShort(1.toShort())            // mono
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2)           // byte rate
        header.putShort(2.toShort())            // block align
        header.putShort(16.toShort())           // bits per sample
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataBytes)
        out.write(header.array())

        val chunkSamples = 8192
        val buf = ByteBuffer.allocate(chunkSamples * 2).order(ByteOrder.LITTLE_ENDIAN)
        var i = 0
        while (i < pcm.size) {
            buf.clear()
            val end = minOf(i + chunkSamples, pcm.size)
            for (j in i until end) buf.putShort(pcm[j])
            out.write(buf.array(), 0, (end - i) * 2)
            i = end
        }
        out.flush()
    }
}
