package app.lawnchair.backup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lawnchair.backup.LawnchairBackup
import app.lawnchair.backup.LauncherProfileAutoSwitcher
import app.lawnchair.ui.preferences.LocalIsExpandedScreen
import app.lawnchair.ui.preferences.LocalNavController
import app.lawnchair.ui.preferences.components.controls.ClickablePreference
import app.lawnchair.ui.preferences.components.layout.PreferenceGroup
import app.lawnchair.ui.preferences.components.layout.PreferenceLayout
import app.lawnchair.ui.preferences.navigation.RestoreQrBackup
import com.android.launcher3.R
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import com.android.launcher3.InvariantDeviceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class LauncherProfile(
    val id: String,
    val name: String,
    val backup: File,
    val info: app.lawnchair.LawnchairProto.BackupInfo,
    val preview: android.graphics.Bitmap?,
)

private object LauncherProfileStore {
    private fun directory(context: android.content.Context) = File(context.filesDir, "launcher_profiles")

    suspend fun list(context: android.content.Context): List<LauncherProfile> = withContext(Dispatchers.IO) {
        directory(context).listFiles { file -> file.extension == "lawnchairbackup" }
            .orEmpty()
            .mapNotNull { backup ->
                val id = backup.nameWithoutExtension
                val nameFile = File(backup.parentFile, "$id.name")
                if (!nameFile.exists()) return@mapNotNull null
                if (File(backup.parentFile, "$id.auto").exists()) return@mapNotNull null
                runCatching {
                    val preview = LawnchairBackup(context, backup.readBytes())
                    preview.readInfoAndPreview()
                    LauncherProfile(id, nameFile.readText(), backup, preview.info, preview.screenshot)
                }.getOrNull()
            }
            .sortedByDescending { it.info.createdAt.seconds }
    }

    suspend fun save(
        context: android.content.Context,
        name: String,
        data: ByteArray,
        autoRollback: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        val folder = directory(context).apply { mkdirs() }
        val id = UUID.randomUUID().toString()
        val backup = File(folder, "$id.lawnchairbackup")
        val nameFile = File(folder, "$id.name")
        backup.writeBytes(data)
        nameFile.writeText(name)
        if (autoRollback) File(folder, "$id.auto").writeText("1")
        id
    }

    suspend fun delete(profile: LauncherProfile) = withContext(Dispatchers.IO) {
        profile.backup.delete()
        File(profile.backup.parentFile, "${profile.id}.name").delete()
        File(profile.backup.parentFile, "${profile.id}.auto").delete()
    }
}

@Composable
fun LauncherProfilesScreen() {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()
    val createBackupViewModel: CreateBackupViewModel = viewModel()
    val screenshot by createBackupViewModel.screenshot.collectAsStateWithLifecycle()
    val screenshotDone by createBackupViewModel.screenshotDone.collectAsStateWithLifecycle()
    var profiles by remember { mutableStateOf<List<LauncherProfile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var dialogOpen by remember { mutableStateOf(false) }
    var profileToDelete by remember { mutableStateOf<LauncherProfile?>(null) }
    var profileName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var autoSwitch by remember { mutableStateOf(LauncherProfileAutoSwitcher.isEnabled(context)) }
    val currentDeviceType = if (context.resources.configuration.smallestScreenWidthDp >= 600) {
        InvariantDeviceProfile.TYPE_TABLET
    } else {
        InvariantDeviceProfile.TYPE_PHONE
    }

    fun refresh() {
        scope.launch {
            loading = true
            profiles = LauncherProfileStore.list(context)
            loading = false
        }
    }
    LaunchedEffect(Unit) { refresh() }

    PreferenceLayout(
        label = stringResource(R.string.launcher_profiles),
        backArrowVisible = !LocalIsExpandedScreen.current,
    ) {
        PreferenceGroup {
            Text(
                text = stringResource(R.string.launcher_profiles_description),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.launcher_profile_auto_switch))
                    Text(
                        stringResource(R.string.launcher_profile_auto_switch_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = autoSwitch,
                    onCheckedChange = {
                        autoSwitch = it
                        LauncherProfileAutoSwitcher.setEnabled(context, it)
                    },
                )
            }
            Button(
                onClick = { profileName = ""; dialogOpen = true },
                enabled = !busy && screenshotDone,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Text(stringResource(R.string.launcher_profile_save))
            }
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally).padding(16.dp))
            } else if (profiles.isEmpty()) {
                Text(
                    text = stringResource(R.string.launcher_profiles_empty),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                profiles.forEach { profile ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        profile.preview?.let { preview ->
                            Surface(
                                modifier = Modifier.size(width = 72.dp, height = 112.dp).clip(MaterialTheme.shapes.medium),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                androidx.compose.foundation.Image(
                                    bitmap = preview.asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        ClickablePreference(
                            label = if (LauncherProfileAutoSwitcher.activeProfileId(context) == profile.id) {
                                stringResource(R.string.launcher_profile_active_name, profile.name)
                            } else {
                                profile.name
                            },
                            subtitle = stringResource(
                                R.string.launcher_profile_details,
                                DateFormat.getDateTimeInstance().format(Date(profile.info.createdAt.seconds * 1000)),
                                profile.info.appCount,
                                profile.info.widgetsCount,
                                stringResource(
                                    if (profile.info.gridState.deviceType == InvariantDeviceProfile.TYPE_TABLET) {
                                        R.string.launcher_profile_tablet
                                    } else {
                                        R.string.launcher_profile_phone
                                    },
                                ),
                            ),
                            confirmationText = if (profile.info.gridState.deviceType != currentDeviceType) {
                                stringResource(R.string.launcher_profile_device_warning)
                            } else {
                                null
                            },
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (busy) return@ClickablePreference
                                scope.launch {
                                    busy = true
                                    runCatching {
                                        val current = LawnchairBackup.createQrTransfer(context, screenshot)
                                        LauncherProfileStore.save(
                                            context,
                                            context.getString(
                                                R.string.launcher_profile_auto_backup_name,
                                                DateFormat.getDateTimeInstance().format(Date()),
                                            ),
                                            current,
                                            autoRollback = true,
                                        )
                                        withContext(Dispatchers.IO) { profile.backup.readBytes() }
                                    }
                                        .onSuccess {
                                            QrTransferStore.put(it, profile.id)
                                            navController.navigate(RestoreQrBackup)
                                        }
                                        .onFailure { error = true }
                                    busy = false
                                    refresh()
                                }
                            },
                        )
                        IconButton(onClick = { if (!busy) profileToDelete = profile }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.launcher_profile_delete))
                        }
                    }
                }
            }
            if (error) {
                Text(
                    text = stringResource(R.string.launcher_profile_error),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (dialogOpen) {
        AlertDialog(
            onDismissRequest = { dialogOpen = false },
            title = { Text(stringResource(R.string.launcher_profile_save)) },
            text = {
                TextField(
                    value = profileName,
                    onValueChange = { profileName = it.take(40) },
                    label = { Text(stringResource(R.string.launcher_profile_name)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = profileName.isNotBlank() && !busy && screenshotDone,
                    onClick = {
                        dialogOpen = false
                        busy = true
                        scope.launch {
                            runCatching { LawnchairBackup.createQrTransfer(context, screenshot) }
                                .onSuccess { data ->
                                    runCatching { LauncherProfileStore.save(context, profileName.trim(), data) }
                                        .onSuccess { LauncherProfileAutoSwitcher.markActive(context, it) }
                                        .onFailure { error = true }
                                }
                                .onFailure { error = true }
                            busy = false
                            refresh()
                        }
                    },
                ) { Text(stringResource(R.string.launcher_profile_save_action)) }
            },
            dismissButton = { OutlinedButton(onClick = { dialogOpen = false }) { Text(stringResource(R.string.launcher_profile_cancel_action)) } },
        )
    }

    profileToDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { profileToDelete = null },
            title = { Text(stringResource(R.string.launcher_profile_delete_title)) },
            text = { Text(stringResource(R.string.launcher_profile_delete_message, profile.name)) },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        profileToDelete = null
                        busy = true
                        scope.launch {
                            LauncherProfileStore.delete(profile)
                            if (LauncherProfileAutoSwitcher.activeProfileId(context) == profile.id) {
                                LauncherProfileAutoSwitcher.markActive(context, null)
                            }
                            busy = false
                            refresh()
                        }
                    },
                ) { Text(stringResource(R.string.launcher_profile_delete)) }
            },
            dismissButton = {
                OutlinedButton(onClick = { profileToDelete = null }) {
                    Text(stringResource(R.string.launcher_profile_cancel_action))
                }
            },
        )
    }
}
