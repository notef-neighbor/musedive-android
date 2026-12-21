// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive

import android.content.Context
import java.util.UUID
import gg.neighbor.musedive.core.command.OwnerPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The owner's choices. Nothing secret lives here (pairing tokens are in [gg.neighbor.musedive.link.PairingStore]). */
class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var setupStep: String?
        get() = prefs.getString("setup_step", null)
        set(value) = prefs.edit().putString("setup_step", value).apply()

    // Persist before sending the first note so a process restart cannot split the conversation.
    @Synchronized
    fun voiceChat(): UUID? {
        val key = "voice_side_chat"
        val saved = prefs.getString(key, null)
        if (saved != null) return runCatching { UUID.fromString(saved) }.getOrNull()
            ?.takeIf { it.version() == 4 && it.variant() == 2 && it.toString() == saved }
        val id = UUID.randomUUID()
        return id.takeIf { prefs.edit().putString(key, id.toString()).commit() }
    }

    private val resident = MutableStateFlow(prefs.getBoolean("resident", true))
    val showAvatar = resident.asStateFlow()

    fun setAvatar(value: Boolean) {
        prefs.edit().putBoolean("resident", value).apply()
        resident.value = value
    }

    private val _cursorImage = MutableStateFlow(prefs.getString(CURSOR_IMAGE, null))
    /** Path of the owner's custom cursor image in app-private storage, or null for the default arrow. */
    val cursorImage: StateFlow<String?> = _cursorImage.asStateFlow()

    fun setCursorImage(path: String?) {
        prefs.edit().apply {
            if (path == null) remove(CURSOR_IMAGE) else putString(CURSOR_IMAGE, path)
        }.apply()
        _cursorImage.value = path
    }

    private val _policy = MutableStateFlow(
        OwnerPolicy(prefs.getBoolean(PAUSED, false), prefs.getStringSet(BLOCKED, emptySet()).orEmpty().toSet()),
    )
    val policy: StateFlow<OwnerPolicy> = _policy.asStateFlow()

    private val _agreed = MutableStateFlow(prefs.getBoolean(AGREED, false))
    /** The prominent disclosure was accepted; no accessibility step comes before it. */
    val agreed: StateFlow<Boolean> = _agreed.asStateFlow()

    /** The owner pressed Start and has not quit: the link comes back after a reboot. */
    var shouldRun: Boolean
        get() = prefs.getBoolean(SHOULD_RUN, false)
        set(value) = prefs.edit().putBoolean(SHOULD_RUN, value).apply()

    fun setPaused(paused: Boolean) {
        prefs.edit().putBoolean(PAUSED, paused).apply()
        _policy.value = _policy.value.copy(paused = paused)
    }

    fun setBlocked(packages: Set<String>) {
        prefs.edit().putStringSet(BLOCKED, packages).apply()
        _policy.value = _policy.value.copy(blockedPackages = packages)
    }

    fun setAgreed(agreed: Boolean) {
        prefs.edit().putBoolean(AGREED, agreed).apply()
        _agreed.value = agreed
    }

    private companion object {
        const val PAUSED = "paused"
        const val BLOCKED = "blocked_packages"
        const val AGREED = "disclosure_agreed"
        const val SHOULD_RUN = "should_run"
        const val CURSOR_IMAGE = "cursor_image"
    }
}
