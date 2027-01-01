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
import kotlinx.coroutines.withTimeoutOrNull

/** Speaks Muse's replies with the phone's text-to-speech (Muse answers gadgets in text). */
class ReplySpeaker(private val context: Context) {
    private val ready = CompletableDeferred<Boolean>()
    private val pending = AtomicInteger(0)
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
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
        val ok = withTimeoutOrNull(INIT_TIMEOUT_MS) { ready.await() } == true
        if (!ok) return
        val text = FinishNotice.speakable(reply).trim()
        if (text.isEmpty()) return
        val wanted = if (JAPANESE.containsMatchIn(text)) Locale.JAPANESE else Locale.getDefault()
        if (tts.setLanguage(wanted) < TextToSpeech.LANG_AVAILABLE) {
            if (tts.setLanguage(Locale.getDefault()) < TextToSpeech.LANG_AVAILABLE) return
        }
        if (pending.getAndIncrement() == 0) {
            _speaking.value = true
            audio.requestAudioFocus(focus)
        }
        tts.setAudioAttributes(attributes)
        val queued = tts.speak(text, TextToSpeech.QUEUE_ADD, null, "reply-${System.nanoTime()}")
        if (queued != TextToSpeech.SUCCESS) finished()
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
        const val INIT_TIMEOUT_MS = 5_000L
        /** Kana or kanji: the reply is Japanese whatever the phone's language. */
        val JAPANESE = Regex("[\\u3040-\\u30ff\\u4e00-\\u9fff]")
    }
}
