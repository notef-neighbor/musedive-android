// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.talk

import android.speech.tts.TextToSpeech
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class TtsLocaleTest {
    private fun voice(
        tag: String,
        quality: Int = 300,
        latency: Int = 200,
        networkRequired: Boolean = false,
        installed: Boolean = true,
    ) = TtsVoiceOption(Locale.forLanguageTag(tag), quality, latency, networkRequired, installed)

    @Test fun downloadedVariantBeatsEngineFallback() {
        // A Canadian phone set to Portuguese reports pt-CA, which has no
        // voice; the user downloaded pt-BR and made it the engine default.
        val chosen = chooseTtsLocale(
            desired = Locale.forLanguageTag("pt-CA"),
            availability = TextToSpeech.LANG_AVAILABLE,
            voices = listOf(voice("pt-PT", quality = 500), voice("pt-BR", quality = 300)),
            preferredLocales = listOf(Locale.forLanguageTag("pt-BR")),
        )
        assertEquals("pt-BR", chosen.toLanguageTag())
    }

    @Test fun onlyDownloadedOfflineVoicesArePicked() {
        val chosen = chooseTtsLocale(
            desired = Locale.forLanguageTag("pt-CA"),
            availability = TextToSpeech.LANG_AVAILABLE,
            voices = listOf(
                voice("pt-BR", networkRequired = true),
                voice("pt-PT", installed = false),
                voice("pt-AO", quality = 100),
            ),
            preferredLocales = listOf(Locale.forLanguageTag("pt-BR")),
        )
        assertEquals("pt-AO", chosen.toLanguageTag())
    }

    @Test fun availableCountryIsKept() {
        val chosen = chooseTtsLocale(
            desired = Locale.forLanguageTag("en-CA"),
            availability = TextToSpeech.LANG_COUNTRY_AVAILABLE,
            voices = listOf(voice("en-US", quality = 500)),
            preferredLocales = listOf(Locale.forLanguageTag("en-US")),
        )
        assertEquals("en-CA", chosen.toLanguageTag())
    }

    @Test fun languageOnlyLocaleIsKeptWhenAvailable() {
        val chosen = chooseTtsLocale(
            desired = Locale.JAPANESE,
            availability = TextToSpeech.LANG_AVAILABLE,
            voices = listOf(voice("ja-JP")),
            preferredLocales = emptyList(),
        )
        assertEquals("ja", chosen.toLanguageTag())
    }

    @Test fun preferredVariantWinsForOtherLanguages() {
        val chosen = chooseTtsLocale(
            desired = Locale.forLanguageTag("es-MX"),
            availability = TextToSpeech.LANG_MISSING_DATA,
            voices = listOf(voice("es-ES", quality = 500), voice("es-US", quality = 300)),
            preferredLocales = listOf(Locale.forLanguageTag("en-US"), Locale.forLanguageTag("es-US")),
        )
        assertEquals("es-US", chosen.toLanguageTag())
    }

    @Test fun scriptIsRespected() {
        val chosen = chooseTtsLocale(
            desired = Locale.forLanguageTag("zh-Hant-TW"),
            availability = TextToSpeech.LANG_AVAILABLE,
            voices = listOf(voice("zh-Hans-CN", quality = 500), voice("zh-Hant-HK", quality = 300)),
            preferredLocales = emptyList(),
        )
        assertEquals("zh-Hant-HK", chosen.toLanguageTag())
    }

    @Test fun noDownloadedVoiceKeepsRequestedLocale() {
        val chosen = chooseTtsLocale(
            desired = Locale.forLanguageTag("pt-CA"),
            availability = TextToSpeech.LANG_AVAILABLE,
            voices = listOf(voice("en-US")),
            preferredLocales = emptyList(),
        )
        assertEquals("pt-CA", chosen.toLanguageTag())
    }
}
