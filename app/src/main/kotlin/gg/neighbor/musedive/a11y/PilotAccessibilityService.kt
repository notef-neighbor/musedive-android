// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.a11y

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import gg.neighbor.musedive.link.MuseLinkService
import gg.neighbor.musedive.museDive
import gg.neighbor.musedive.talk.TalkActivity
import gg.neighbor.musedive.talk.TalkTrigger

/**
 * MuseDive's hands and eyes on Android. Optional UI helpers must never take down the accessibility service:
 * some Android vendor builds are stricter about accessibility overlays and button callbacks than AOSP.
 */
class PilotAccessibilityService : AccessibilityService() {
    val cursor = MuseCursor(this)
    private var companionFace: MuseCompanion? = null
    @Volatile var lastEventMs: Long = 0
        private set

    private val buttonCallback = object : AccessibilityButtonController.AccessibilityButtonCallback() {
        override fun onClicked(controller: AccessibilityButtonController) {
            TalkTrigger.press(this@PilotAccessibilityService)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()

        // These features are optional. Isolate failures so an OEM-specific overlay or button issue does not
        // crash the AccessibilityService itself (Android Settings then labels it "malfunctioning").
        runCatching { PaymentStop.dismiss(this) }
            .onFailure { Log.e(TAG, "Payment notification cleanup failed", it) }

        current = this

        companionFace?.let { old ->
            runCatching { old.stop() }
                .onFailure { Log.e(TAG, "Previous companion overlay cleanup failed", it) }
        }
        companionFace = runCatching { MuseCompanion(this).also { it.start() } }
            .onFailure { Log.e(TAG, "Companion overlay startup failed; continuing without avatar", it) }
            .getOrNull()

        lastEventMs = SystemClock.uptimeMillis()

        runCatching {
            accessibilityButtonController.registerAccessibilityButtonCallback(buttonCallback)
        }.onFailure {
            Log.e(TAG, "Accessibility button unavailable; service will continue without shortcut", it)
        }

        val prefs = runCatching { museDive.prefs }
            .onFailure { Log.e(TAG, "Could not read app preferences during service startup", it) }
            .getOrNull() ?: return

        if (prefs.agreed.value && prefs.shouldRun && !MuseLinkService.running.value) {
            val started = runCatching {
                MuseLinkService.start(this, withMicrophone = false)
            }.onFailure {
                Log.e(TAG, "Could not start Muse link from AccessibilityService", it)
            }.getOrDefault(false)

            if (!started) {
                // Android refused the background start: an accessibility service may open an activity, and the
                // invisible TalkActivity starts the link from the foreground.
                runCatching {
                    startActivity(TalkTrigger.intent(this).putExtra(TalkActivity.EXTRA_START_ONLY, true))
                }.onFailure {
                    Log.e(TAG, "Could not open the link-start fallback activity", it)
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        lastEventMs = SystemClock.uptimeMillis()
        if (current !== this || event == null || !PaymentStop.matches(event.eventType, event.packageName)) return

        // Preserve shouldRun so the owner can restart the link by re-enabling accessibility.
        runCatching { disableSelf() }
            .onFailure { Log.e(TAG, "Could not disable service after payment window", it) }
        clear()
        runCatching { stopService(Intent(this, MuseLinkService::class.java)) }
            .onFailure { Log.e(TAG, "Could not stop Muse link after payment window", it) }
        runCatching { PaymentStop.remind(this) }
            .onFailure { Log.e(TAG, "Could not show payment reminder", it) }
    }

    override fun onInterrupt() {
        runCatching { cursor.clear() }
            .onFailure { Log.e(TAG, "Could not clear accessibility cursor on interrupt", it) }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        clear()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        clear()
        super.onDestroy()
    }

    private fun clear() {
        companionFace?.let { face ->
            runCatching { face.stop() }
                .onFailure { Log.e(TAG, "Companion overlay cleanup failed", it) }
        }
        companionFace = null
        runCatching { cursor.clear() }
            .onFailure { Log.e(TAG, "Cursor cleanup failed", it) }
        runCatching {
            accessibilityButtonController.unregisterAccessibilityButtonCallback(buttonCallback)
        }.onFailure {
            Log.w(TAG, "Accessibility button callback was not registered or cannot be removed", it)
        }
        if (current === this) current = null
    }

    companion object {
        private const val TAG = "MuseDiveA11y"

        /** The connected service, or null while the owner has it turned off. */
        @Volatile var current: PilotAccessibilityService? = null
            private set
    }
}
