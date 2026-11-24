package com.sylauncher.tv.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.sylauncher.tv.Actions
import com.sylauncher.tv.R
import com.sylauncher.tv.data.ConfigStore
import com.sylauncher.tv.data.LauncherConfig
import com.sylauncher.tv.data.Updates
import kotlinx.coroutines.launch

/** True when the release saved by the last check is newer than the installed app. */
@Composable
fun rememberUpdateAvailable(config: LauncherConfig): Boolean {
    val context = LocalContext.current
    val installed = remember { Updates.installedVersion(context) }
    return config.updateTag.isNotEmpty() && Updates.isNewer(config.updateTag, installed)
}

/** First-run question: "Should we tell you when a new version is out?" */
@Composable
fun UpdatePromptDialog(onChoose: (Int) -> Unit) {
    Dialog(onDismissRequest = { onChoose(Updates.MODE_MANUAL) }) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                Modifier.width(520.dp).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.update_prompt_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.update_prompt_text),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val f = initialFocus()
                TButton(
                    onClick = { onChoose(Updates.MODE_NOTIFY) },
                    modifier = Modifier.focusRequester(f),
                ) { Text(stringResource(R.string.update_prompt_yes)) }
                TButton(onClick = { onChoose(Updates.MODE_MANUAL) }) {
                    Text(stringResource(R.string.update_prompt_no))
                }
            }
        }
    }
}

/** Settings → Updates: daily notifications on/off, check now, install the update (or open the download page). */
@Composable
fun UpdateSettingsScreen(config: LauncherConfig, store: ConfigStore, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = remember { Updates.installedVersion(context) }
    val newer = config.updateTag.isNotEmpty() && Updates.isNewer(config.updateTag, installed)
    // 0 idle, 1 checking, 2 up to date, 3 failed
    var state by remember { mutableIntStateOf(0) }
    // download progress: -1 idle, 0..100 downloading
    var progress by remember { mutableIntStateOf(-1) }
    var downloadError by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(R.string.item_updates),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(bottom = 12.dp, start = 8.dp),
        )
        SettingsItem(
            selected = false,
            onClick = {
                val on = config.updateMode != Updates.MODE_NOTIFY
                scope.launch {
                    store.update {
                        it.copy(updateMode = if (on) Updates.MODE_NOTIFY else Updates.MODE_MANUAL)
                    }
                }
            },
            headlineContent = { Text(stringResource(R.string.update_notify)) },
            supportingContent = { Text(stringResource(R.string.update_notify_sub)) },
            trailingContent = { CheckMark(checked = config.updateMode == Updates.MODE_NOTIFY) },
        )
        SettingsItem(
            selected = false,
            onClick = {
                if (state != 1) {
                    state = 1
                    scope.launch {
                        state = if (Updates.checkAndStore(store)) 2 else 3
                    }
                }
            },
            headlineContent = { Text(stringResource(R.string.update_check_now)) },
            supportingContent = {
                Text(
                    when {
                        state == 1 -> stringResource(R.string.update_checking)
                        state == 3 -> stringResource(R.string.update_failed)
                        newer -> stringResource(R.string.update_available, config.updateTag)
                        state == 2 || config.updateLastCheck > 0 -> stringResource(R.string.update_latest, installed)
                        else -> stringResource(R.string.update_installed, installed)
                    }
                )
            },
        )
        if (newer) {
            if (config.updateApk.isNotEmpty()) {
                SettingsItem(
                    selected = false,
                    onClick = {
                        if (!Updates.canInstall(context)) {
                            // first time: Android asks the user to allow this launcher to install apps
                            Actions.toast(context, context.getString(R.string.update_allow))
                            Updates.openInstallPermission(context)
                        } else if (progress < 0) {
                            downloadError = ""
                            progress = 0
                            scope.launch {
                                runCatching { Updates.downloadApk(context, config.updateApk) { progress = it } }
                                    .onSuccess { apk -> runCatching { Updates.install(context, apk) } }
                                    .onFailure { downloadError = it.message.orEmpty().ifEmpty { "error" } }
                                progress = -1
                            }
                        }
                    },
                    headlineContent = { Text(stringResource(R.string.update_install)) },
                    supportingContent = {
                        Text(
                            when {
                                progress >= 0 -> stringResource(R.string.update_downloading, progress)
                                downloadError.isNotEmpty() -> stringResource(R.string.update_download_failed, downloadError)
                                else -> config.updateTag
                            }
                        )
                    },
                )
            }
            SettingsItem(
                selected = false,
                onClick = {
                    val url = config.updateUrl.ifEmpty { Updates.PAGE }
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }.onFailure { Actions.toast(context, url) }
                },
                headlineContent = { Text(stringResource(R.string.update_open)) },
                supportingContent = { Text(config.updateUrl.ifEmpty { Updates.PAGE }) },
            )
            if (config.updateNotes.isNotEmpty()) {
                Text(
                    config.updateNotes,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                )
            }
        }
    }
}
