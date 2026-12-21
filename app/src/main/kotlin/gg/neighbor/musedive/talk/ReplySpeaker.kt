// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.talk

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.LocaleList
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
    // Captured before the first setLanguage call: afterwards the engine's
    // default voice reflects our last reply, not the user's configuration.
    private var engineDefaultLocale: Locale? = null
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
        tts.language = localeFor(text)
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "reply-${System.nanoTime()}")
    }

    private fun localeFor(text: String): Locale {
        if (engineDefaultLocale == null) {
            engineDefaultLocale = runCatching { tts.defaultVoice?.locale ?: tts.defaultLanguage }.getOrNull()
        }
        val desired = if (JAPANESE.containsMatchIn(text)) Locale.JAPANESE else Locale.getDefault()
        val voices = runCatching { tts.voices }.getOrNull().orEmpty().map { voice ->
            TtsVoiceOption(
                locale = voice.locale,
                quality = voice.quality,
                latency = voice.latency,
                networkRequired = voice.isNetworkConnectionRequired,
                installed = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features,
            )
        }
        val preferred = buildList {
            engineDefaultLocale?.let(::add)
            val configured = context.resources.configuration.locales
            for (index in 0 until configured.size()) add(configured[index])
            val system = LocaleList.getDefault()
            for (index in 0 until system.size()) add(system[index])
        }
        return chooseTtsLocale(
            desired = desired,
            availability = runCatching { tts.isLanguageAvailable(desired) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED),
            voices = voices,
            preferredLocales = preferred,
        )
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
        /** Kana or kanji: the reply is Japanese whatever the phone's language. */
        val JAPANESE = Regex("[\\u3040-\\u30ff\\u4e00-\\u9fff]")
    }
}
