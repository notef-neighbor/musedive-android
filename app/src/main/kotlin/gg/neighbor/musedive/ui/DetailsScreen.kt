// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import gg.neighbor.musedive.AppStatus
import gg.neighbor.musedive.BuildConfig
import gg.neighbor.musedive.CursorImage
import gg.neighbor.musedive.R
import gg.neighbor.musedive.a11y.AppLauncher
import gg.neighbor.musedive.cue.Notifications
import gg.neighbor.musedive.link.MuseLinkService
import gg.neighbor.musedive.museDive
import gg.neighbor.musedive.ui.theme.ActionRow
import gg.neighbor.musedive.ui.theme.Key
import gg.neighbor.musedive.ui.theme.Module
import gg.neighbor.musedive.ui.theme.MuseType
import gg.neighbor.musedive.ui.theme.PageTop
import gg.neighbor.musedive.ui.theme.SectionHeading
import gg.neighbor.musedive.ui.theme.Signal
import gg.neighbor.musedive.ui.theme.Space
import gg.neighbor.musedive.ui.theme.StatusRow

@Composable
fun DetailsScreen(setup: SetupState, onBack: () -> Unit, onPair: () -> Unit, onSetup: () -> Unit) {
    val context = LocalContext.current
    val app = context.museDive
    val link by app.status.link.collectAsState()
    val trace by app.status.trace.entries.collectAsState()
    val heard by app.status.heard.collectAsState()
    val reply by app.status.reply.collectAsState()
    val hasTurn = heard.isNotBlank() || reply.isNotBlank()
    val policy by app.prefs.policy.collectAsState()
    val cursorImage by app.prefs.cursorImage.collectAsState()
    val pickCursor = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) CursorImage.save(context, uri)?.let(app.prefs::setCursorImage)
    }
    val running by MuseLinkService.running.collectAsState()
    val apps = remember {
        AppLauncher(context).apps().filter { it.packageName != context.packageName }.sortedBy { it.label.lowercase() }
    }
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(R.string.details_confirm_forget)) },
            confirmButton = {
                Key(stringResource(R.string.details_forget), {
                    confirm = false
                    app.pairing.clear()
                    MuseLinkService.instance?.restartLink()
                }, fill = Signal.stop)
            },
            dismissButton = { Key(stringResource(R.string.details_keep), { confirm = false }) },
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = Space.side)) {
            item {
                PageTop(stringResource(R.string.details_title), onBack)
                LanguagePicker()
                SectionHeading("02", stringResource(R.string.details_link))
                Module {
                    Text(stringResource(if (policy.paused) R.string.link_paused else Notifications.linkText(link)),
                        style = MuseType.headline)
                    (link as? AppStatus.Link.Retrying)?.let {
                        Text(stringResource(R.string.link_retrying_reason, it.reason), style = MuseType.note)
                    }
                    Toggle(stringResource(R.string.home_running), running) { on ->
                        when {
                            !on -> MuseLinkService.quit(context)
                            !setup.essentials -> onSetup()
                            else -> MuseLinkService.start(context, withMicrophone = setup.microphone)
                        }
                    }
                    Toggle(stringResource(R.string.home_pause), policy.paused, app.prefs::setPaused)
                }
                SectionHeading("03", stringResource(R.string.details_setup))
                Module {
                    SetupLamp(R.string.setup_accessibility, setup.accessibility)
                    SetupLamp(R.string.setup_mic, setup.microphone)
                    SetupLamp(R.string.setup_notifications, setup.notifications)
                    SetupLamp(R.string.setup_battery, setup.battery)
                    SetupLamp(R.string.setup_pairing, setup.paired)
                    ActionRow(stringResource(R.string.home_setup), onSetup, outward = false)
                    ActionRow(stringResource(R.string.pair_title), if (setup.agreed) onPair else onSetup, outward = false)
                    if (setup.paired) Key(stringResource(R.string.details_forget), { confirm = true })
                }
                if (hasTurn) {
                    SectionHeading("04", stringResource(R.string.details_last_turn))
                    Module {
                        if (heard.isNotBlank()) Text(stringResource(R.string.home_you, heard))
                        if (reply.isNotBlank()) Text(stringResource(R.string.home_muse, reply))
                    }
                }
                SectionHeading(if (hasTurn) "05" else "04", stringResource(R.string.details_commands))
                if (trace.isEmpty()) Text(stringResource(R.string.details_no_commands), style = MuseType.note)
            }
            items(trace) { entry ->
                Text(
                    stringResource(R.string.details_command_line, entry.command, entry.code, entry.durationMs),
                    style = MuseType.mono,
                    color = if (entry.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
            }
            item {
                SectionHeading(if (hasTurn) "06" else "05", stringResource(R.string.details_blocked))
                Text(stringResource(R.string.details_blocked_body), style = MuseType.note)
            }
            items(apps, key = { it.packageName + "/" + it.label }) { launcher ->
                val blocked = launcher.packageName in policy.blockedPackages
                Row(
                    Modifier.fillMaxWidth().toggleable(blocked, role = Role.Checkbox) { on ->
                        val packages = policy.blockedPackages
                        app.prefs.setBlocked(if (on) packages + launcher.packageName else packages - launcher.packageName)
                    }.padding(vertical = Space.m),
                    horizontalArrangement = Arrangement.spacedBy(Space.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = blocked, onCheckedChange = null)
                    Text(launcher.label)
                }
            }
            item {
                SectionHeading(if (hasTurn) "07" else "06", stringResource(R.string.details_cursor))
                Text(stringResource(R.string.details_cursor_body), style = MuseType.note)
                Module {
                    val cursorState = stringResource(
                        if (cursorImage != null) R.string.details_cursor_custom
                        else R.string.details_cursor_default,
                    )
                    StatusRow(stringResource(R.string.details_cursor), cursorImage != null, cursorState, cursorState)
                    ActionRow(stringResource(R.string.details_cursor_choose), {
                        pickCursor.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    }, outward = false)
                    if (cursorImage != null) {
                        ActionRow(stringResource(R.string.details_cursor_reset), {
                            CursorImage.clear(context)
                            app.prefs.setCursorImage(null)
                        }, outward = false)
                    }
                }
                Text(stringResource(R.string.details_version, BuildConfig.VERSION_NAME),
                    Modifier.padding(vertical = Space.xl), style = MuseType.small)
            }
        }
    }
}

@Composable
private fun SetupLamp(label: Int, ok: Boolean) {
    val value = stringResource(if (ok) R.string.done_mark else R.string.state_off)
    StatusRow(stringResource(label), ok, value, value)
}

@Composable
private fun Toggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change).padding(vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MuseType.note)
        Switch(checked, onCheckedChange = null)
    }
}
