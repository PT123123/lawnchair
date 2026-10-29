package app.lawnchair.backup

import android.content.Context
import android.util.Log
import app.lawnchair.LawnchairProto.BackupInfo
import com.android.launcher3.InvariantDeviceProfile
import java.io.File
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** Optional one-time profile application when a device form factor has no active profile yet. */
object LauncherProfileAutoSwitcher {
    private const val TAG = "LauncherProfiles"
    private const val SETTINGS = "launcher_profile_settings"
    private const val AUTO_SWITCH = "auto_switch_by_device"
    private const val ACTIVE_PHONE = "active_phone_profile"
    private const val ACTIVE_TABLET = "active_tablet_profile"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getBoolean(AUTO_SWITCH, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
            .edit().putBoolean(AUTO_SWITCH, enabled).apply()
    }

    fun markActive(context: Context, profileId: String?) {
        val key = activeKey(context) ?: return
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
            .edit().putString(key, profileId).apply()
    }

    fun activeProfileId(context: Context): String? {
        val key = activeKey(context) ?: return null
        return context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getString(key, null)
    }

    fun applyMatchingProfileAtStartup(context: Context) {
        if (!isEnabled(context)) return
        val profileKey = activeKey(context) ?: return
        runCatching {
            val settings = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
            val selectedProfileId = settings.getString(profileKey, null)
            val profile = selectedProfileId?.let { findProfile(context, it) }
                ?: findNewestProfile(context)
                ?: return
            if (selectedProfileId == profile.first) return
            runBlocking(Dispatchers.IO) {
                LawnchairBackup(context, profile.second.readBytes())
                    .restore(LawnchairBackup.INCLUDE_LAYOUT_AND_SETTINGS)
            }
            settings.edit().putString(profileKey, profile.first).apply()
        }.onFailure { Log.e(TAG, "Could not apply the device profile", it) }
    }

    private fun activeKey(context: Context): String? = when (currentDeviceType(context)) {
        InvariantDeviceProfile.TYPE_PHONE -> ACTIVE_PHONE
        InvariantDeviceProfile.TYPE_TABLET -> ACTIVE_TABLET
        else -> null
    }

    private fun currentDeviceType(context: Context): Int =
        if (context.resources.configuration.smallestScreenWidthDp >= 600) {
            InvariantDeviceProfile.TYPE_TABLET
        } else {
            InvariantDeviceProfile.TYPE_PHONE
        }

    private fun findNewestProfile(context: Context): Pair<String, File>? {
        val type = currentDeviceType(context)
        val directory = File(context.filesDir, "launcher_profiles")
        return directory.listFiles { file -> file.extension == "lawnchairbackup" }
            .orEmpty()
            .mapNotNull { backup ->
                val name = File(directory, "${backup.nameWithoutExtension}.name")
                if (!name.exists()) return@mapNotNull null
                if (File(directory, "${backup.nameWithoutExtension}.auto").exists()) return@mapNotNull null
                val info = readBackupInfo(backup) ?: return@mapNotNull null
                if (info.gridState.deviceType != type) return@mapNotNull null
                Triple(backup.nameWithoutExtension, backup, info.createdAt.seconds)
            }
            .maxByOrNull { it.third }
            ?.let { it.first to it.second }
    }

    private fun findProfile(context: Context, profileId: String): Pair<String, File>? {
        val directory = File(context.filesDir, "launcher_profiles")
        val backup = File(directory, "$profileId.lawnchairbackup")
        val name = File(directory, "$profileId.name")
        if (!backup.isFile || !name.isFile || File(directory, "$profileId.auto").exists()) return null
        val info = readBackupInfo(backup) ?: return null
        if (info.gridState.deviceType != currentDeviceType(context)) return null
        return profileId to backup
    }

    private fun readBackupInfo(file: File): BackupInfo? {
        ZipInputStream(file.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == LawnchairBackup.INFO_FILE_NAME) return BackupInfo.parseFrom(zip)
            }
        }
        return null
    }
}
