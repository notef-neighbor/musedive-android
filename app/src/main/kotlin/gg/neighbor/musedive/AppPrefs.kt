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

    private val _policy = MutableStateFlow(
        OwnerPolicy(prefs.getBoolean(PAUSED, false), prefs.getStringSet(BLOCKED, emptySet()).orEmpty().toSet()),
    )
    val policy: StateFlow<OwnerPolicy> = _policy.asStateFlow()

    private val _agreed = MutableStateFlow(prefs.getBoolean(AGREED, false))
    /** The prominent disclosure was accepted; no accessibility step comes before it. */
    val agreed: StateFlow<Boolean> = _agreed.asStateFlow()

    private val _accessibilityButton = MutableStateFlow(prefs.getBoolean(A11Y_BUTTON, false))
    /** Opt-in floating accessibility button; off by default because Nubia/RedMagic hides the toggle when set in XML. */
    val accessibilityButton: StateFlow<Boolean> = _accessibilityButton.asStateFlow()

    private val _pushToTalk = MutableStateFlow(prefs.getBoolean(PUSH_TO_TALK, true))
    /** Default true: tap once to record, tap again to send (avoids ambient/silence hallucinations). */
    val pushToTalk: StateFlow<Boolean> = _pushToTalk.asStateFlow()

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

    var savedBluetoothName: String?
        get() = prefs.getString(SAVED_BT_NAME, null)
        set(value) {
            if (value == null) prefs.edit().remove(SAVED_BT_NAME).apply()
            else prefs.edit().putString(SAVED_BT_NAME, value).apply()
        }

    fun setAccessibilityButton(enabled: Boolean) {
        prefs.edit().putBoolean(A11Y_BUTTON, enabled).apply()
        _accessibilityButton.value = enabled
    }

    fun setPushToTalk(enabled: Boolean) {
        prefs.edit().putBoolean(PUSH_TO_TALK, enabled).apply()
        _pushToTalk.value = enabled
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
        const val SAVED_BT_NAME = "saved_bt_name"
        const val A11Y_BUTTON = "a11y_button"
        const val PUSH_TO_TALK = "push_to_talk"
    }
}
