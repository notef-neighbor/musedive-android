// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.talk

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import gg.neighbor.musedive.core.cue.FinishNotice
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Speaks Muse's replies with the phone's text-to-speech (Muse answers gadgets in text). */
class ReplySpeaker(private val context: Context) {
    private val ready = CompletableDeferred<Boolean>()
    private val pending = AtomicInteger(0)
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
        .build()

    private val tts: TextToSpeech = TextToSpeech(context) { status -> ready.complete(status == TextToSpeech.SUCCESS) }.apply {
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finished()
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finished()
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finished()
        })
    }

    suspend fun speak(reply: String) {
        if (!ready.await()) return
        val text = FinishNotice.speakable(reply).trim()
        if (text.isEmpty()) return
        if (pending.getAndIncrement() == 0) {
            _speaking.value = true
            audio.requestAudioFocus(focus)
        }
        tts.language = when {
            KANA.containsMatchIn(text) -> Locale.JAPANESE
            HANZI.containsMatchIn(text) -> Locale.SIMPLIFIED_CHINESE
            else -> Locale.getDefault()
        }
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "reply-${System.nanoTime()}")
    }

    fun stop() {
        tts.stop()
        pending.set(0)
        idle()
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }

    private fun finished() {
        if (pending.decrementAndGet() <= 0) {
            pending.set(0)
            idle()
        }
    }

    private fun idle() {
        _speaking.value = false
        audio.abandonAudioFocusRequest(focus)
    }

    private companion object {
        /** Kana: the reply is Japanese whatever the phone's language. Kanji alone is
         *  ambiguous (Chinese replies use hanzi too), so hanzi without kana is read
         *  as Simplified Chinese instead of being misread as Japanese. */
        val KANA = Regex("[\\u3040-\\u30ff\\u31f0-\\u31ff\\uff66-\\uff9f]")
        val HANZI = Regex("[\\u4e00-\\u9fff]")
    }
}
