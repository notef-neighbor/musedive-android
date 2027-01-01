// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.ui

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import gg.neighbor.musedive.R
import gg.neighbor.musedive.ui.theme.Key
import gg.neighbor.musedive.ui.theme.Module
import gg.neighbor.musedive.ui.theme.SectionHeading
import gg.neighbor.musedive.ui.theme.Signal
import gg.neighbor.musedive.ui.theme.Space

object Language {
    private fun prefs(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)

    fun wrap(context: Context): Context {
        val prefs = prefs(context)
        val tag = prefs.getString("choice", "en") ?: "en"
        if (Build.VERSION.SDK_INT >= 33) {
            // An empty list after the first launch means the owner chose Android's system default.
            if (!prefs.getBoolean("initialized", false)) {
                val manager = context.getSystemService(LocaleManager::class.java)
                if (manager.applicationLocales.isEmpty) manager.applicationLocales = LocaleList.forLanguageTags(tag)
                prefs.edit().putBoolean("initialized", true).apply()
            }
            return context
        }
        return context.createConfigurationContext(Configuration().apply { setLocales(LocaleList.forLanguageTags(tag)) })
    }

    fun choose(context: Context, tag: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            prefs(context).edit().putString("choice", tag).apply()
        }
    }
}

@Composable
fun LanguagePicker(code: String = "01") {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val locale = LocalConfiguration.current.locales[0]
    val language = when {
        locale.language == "ja" -> "ja"
        // Only Simplified Chinese highlights the zh-CN option; Traditional
        // (Hant script or TW/HK/MO) must not be mistaken for it.
        locale.language == "zh" && locale.script != "Hant" &&
            locale.country !in setOf("TW", "HK", "MO") -> "zh-CN"
        else -> "en"
    }
    SectionHeading(code, stringResource(R.string.details_language))
    Module {
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            for ((tag, label) in listOf("en" to R.string.language_english, "ja" to R.string.language_japanese, "zh-CN" to R.string.language_chinese)) {
                val active = language == tag
                Key(
                    stringResource(label),
                    onClick = {
                        Language.choose(context, tag)
                        if (!active && Build.VERSION.SDK_INT < 33) activity?.recreate()
                    },
                    modifier = Modifier.weight(1f).semantics { selected = active },
                    fill = if (active) Signal.hero else null,
                )
            }
        }
    }
}
