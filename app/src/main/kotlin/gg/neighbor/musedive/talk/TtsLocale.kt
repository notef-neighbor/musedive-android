// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.talk

import android.speech.tts.TextToSpeech
import java.util.Locale

/** The parts of a [android.speech.tts.Voice] that locale selection needs. */
internal data class TtsVoiceOption(
    val locale: Locale,
    val quality: Int,
    val latency: Int,
    val networkRequired: Boolean,
    val installed: Boolean,
)

/**
 * Picks the locale to hand to the TTS engine.
 *
 * Some phones report a locale the engine has no voice for. A Canadian phone
 * set to Portuguese, for example, can report pt-CA while the downloaded
 * voices are pt-BR and pt-PT. Passing pt-CA to the engine lets it fall back
 * to whichever variant it prefers, ignoring the variant the user downloaded
 * and configured as the engine default.
 *
 * When the exact country is unavailable, prefer a downloaded, offline voice
 * in the same language. The engine's original default locale and the user's
 * locale list break ties between variants, then voice quality and latency.
 * If no such voice exists, keep the requested locale and let the engine do
 * its usual fallback.
 */
internal fun chooseTtsLocale(
    desired: Locale,
    availability: Int,
    voices: Collection<TtsVoiceOption>,
    preferredLocales: List<Locale>,
): Locale {
    val exactEnough = if (desired.country.isEmpty()) {
        availability >= TextToSpeech.LANG_AVAILABLE
    } else {
        availability >= TextToSpeech.LANG_COUNTRY_AVAILABLE
    }
    if (exactEnough) return desired

    fun preferenceRank(candidate: Locale): Int {
        val index = preferredLocales.indexOfFirst { preferred ->
            preferred.language == candidate.language &&
                (preferred.country.isEmpty() || preferred.country == candidate.country)
        }
        return if (index >= 0) index else Int.MAX_VALUE
    }

    fun scriptRank(candidate: Locale): Int = when {
        desired.script.isEmpty() || candidate.script.isEmpty() -> 1
        desired.script == candidate.script -> 0
        else -> 2
    }

    return voices.asSequence()
        .filter { it.installed && !it.networkRequired }
        .filter { it.locale.language == desired.language }
        .sortedWith(
            compareBy<TtsVoiceOption> { preferenceRank(it.locale) }
                .thenBy { scriptRank(it.locale) }
                .thenByDescending { it.quality }
                .thenBy { it.latency }
                .thenBy { it.locale.toLanguageTag() },
        )
        .firstOrNull()
        ?.locale
        ?: desired
}
