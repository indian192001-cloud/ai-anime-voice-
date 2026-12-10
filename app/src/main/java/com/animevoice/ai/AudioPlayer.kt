package com.animevoice.ai

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Plays a [GeneratedClip] with AudioTrack (static mode) and supports play, pause, resume and stop. */
class AudioPlayer(private val scope: CoroutineScope) {
    enum class State { Idle, Playing, Paused }

    private val _state = MutableStateFlow(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    private var track: AudioTrack? = null
    private var pollJob: Job? = null
    private var totalFrames = 0

    /** Starts playback from the beginning. Throws if the audio device cannot be opened. */
    fun play(clip: GeneratedClip) {
        stop()
        val frames = clip.pcm.size
        if (frames == 0) return
        val newTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(clip.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(frames * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        val written = newTrack.write(clip.pcm, 0, frames)
        if (written != frames) {
            newTrack.release()
            throw IllegalStateException("Could not load audio into the player")
        }
        totalFrames = frames
        track = newTrack
        newTrack.play()
        _state.value = State.Playing
        _progress.value = 0f

        pollJob = scope.launch {
            while (isActive) {
                delay(40)
                val t = track ?: break
                val head = t.playbackHeadPosition
                _progress.value = (head.toFloat() / totalFrames).coerceIn(0f, 1f)
                if (head >= totalFrames) {
                    stop()
                    break
                }
            }
        }
    }

    fun pause() {
        val t = track ?: return
        if (_state.value == State.Playing) {
            t.pause()
            _state.value = State.Paused
        }
    }

    fun resume() {
        val t = track ?: return
        if (_state.value == State.Paused) {
            t.play()
            _state.value = State.Playing
        }
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        track?.let {
            try { it.stop() } catch (e: IllegalStateException) { /* already stopped */ }
            it.release()
        }
        track = null
        _state.value = State.Idle
        _progress.value = 0f
    }

    fun release() = stop()
}
