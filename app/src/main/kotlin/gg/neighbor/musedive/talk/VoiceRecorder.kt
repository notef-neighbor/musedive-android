// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.talk

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import gg.neighbor.musedive.core.muse.MuseVoiceNote
import gg.neighbor.musedive.core.muse.VoiceEndDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** One spoken note: 16 kHz mono PCM until the speaker goes quiet, the length limit, or [finishNow]. */
class VoiceRecorder(private val context: Context) {
    class Note(val pcm: ShortArray, val heardSpeech: Boolean)

    @Volatile private var finish = false

    fun finishNow() {
        finish = true
    }

    fun permitted() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Null when the microphone could not be opened (no permission, or another app holds it). */
    @SuppressLint("MissingPermission")
    suspend fun record(autoStop: Boolean = false): Note? = withContext(Dispatchers.IO) {
        if (!permitted()) return@withContext null
        finish = false
        val rate = MuseVoiceNote.RATE
        val block = rate / 10
        val minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, block * 2 * 4))
        }.getOrNull() ?: return@withContext null
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext null
        }
        val detector = VoiceEndDetector(rate, autoStop = autoStop)
        val kept = ArrayList<ShortArray>()
        var skip = rate * SKIP_MS / 1000
        try {
            recorder.startRecording()
            val buffer = ShortArray(block)
            while (currentCoroutineContext().isActive && !finish) {
                val n = recorder.read(buffer, 0, block)
                if (n <= 0) break
                var chunk = buffer.copyOf(n)
                if (skip > 0) {
                    val drop = minOf(skip, n)
                    skip -= drop
                    chunk = chunk.copyOfRange(drop, n)
                    if (chunk.isEmpty()) continue
                }
                kept += chunk
                if (detector.feed(chunk)) break
            }
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
        val pcm = ShortArray(kept.sumOf { it.size })
        var at = 0
        kept.forEach { it.copyInto(pcm, at); at += it.size }
        if (!detector.heardSpeech || pcm.isEmpty()) {
            return@withContext Note(ShortArray(0), heardSpeech = false)
        }
        val leadSamples = rate * LEAD_PAD_MS / 1000
        val tailSamples = rate * TAIL_PAD_MS / 1000
        val start = (detector.firstSpeechSample - leadSamples).coerceIn(0, pcm.size)
        val end = (detector.lastSpeechSample + tailSamples).coerceIn(start, pcm.size)
        Note(pcm.copyOfRange(start, end), heardSpeech = true)
    }

    private companion object {
        /** Drops the start tone from the note (the iPhone drops 0.4 s; Android's tone is shorter). */
        const val SKIP_MS = 300
        const val LEAD_PAD_MS = 200
        const val TAIL_PAD_MS = 300
    }
}
