package app.lawnchair.backup

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import app.lawnchair.LawnchairProto.BackupInfo
import app.lawnchair.util.hasFlag
import app.lawnchair.util.scaleDownTo
import app.lawnchair.util.scaleDownToDisplaySize
import app.lawnchair.wallpaper.WallpaperColorsCompat
import app.lawnchair.wallpaper.WallpaperManagerCompat
import com.android.launcher3.BuildConfig
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherFiles
import com.android.launcher3.LauncherSettings
import com.android.launcher3.R
import com.android.launcher3.model.DeviceGridState
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.provider.RestoreDbTask
import com.google.protobuf.Timestamp
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LawnchairBackup(
    private val context: Context,
    private val uri: Uri? = null,
    private val backupData: ByteArray? = null,
) {
    constructor(context: Context, backupData: ByteArray) : this(context, null, backupData)

    lateinit var info: BackupInfo
    var screenshot: Bitmap? = null
    var wallpaper: Bitmap? = null

    suspend fun readInfoAndPreview() {
        var tmpScreenshot: Bitmap? = null
        var tmpWallpaper: Bitmap? = null
        readZip(
            mapOf(
                INFO_FILE_NAME to { info = BackupInfo.newBuilder().mergeFrom(it).build() },
                SCREENSHOT_FILE_NAME to { tmpScreenshot = BitmapFactory.decodeStream(it) },
                WALLPAPER_FILE_NAME to { tmpWallpaper = BitmapFactory.decodeStream(it) },
            ),
        )
        val size = max(info.previewWidth, info.previewHeight).coerceAtMost(4000)
        screenshot = tmpScreenshot?.scaleDownTo(size)
        wallpaper = tmpWallpaper?.scaleDownToDisplaySize(context)
    }

    suspend fun restore(selectedContents: Int) {
        val handlers = mutableMapOf<String, suspend (InputStream) -> Unit>()
        val contents = selectedContents and info.contents
        if (contents.hasFlag(INCLUDE_LAYOUT_AND_SETTINGS)) {
            File(context.filesDir, "widget_stacks.json").delete()
            handlers.putAll(
                getFiles(context, forRestore = true).mapValues { entry ->
                    {
                        val file = entry.value
                        file.parentFile?.mkdirs()
                        file.outputStream().use { out -> it.copyTo(out) }
                    }
                },
            )
        }
        if (contents.hasFlag(INCLUDE_WALLPAPER)) {
            handlers[WALLPAPER_FILE_NAME] = {
                val wallpaperManager = WallpaperManager.getInstance(context)
                wallpaperManager.setBitmap(BitmapFactory.decodeStream(it))
            }
        }
        context.getDatabasePath(LAUNCHER_DB_FILE_NAME).parentFile?.deleteRecursively()
        readZip(handlers)
        // Written after the zip has been extracted: the backed up preferences file is one of
        // the restored entries, so writing the grid state first would let it be overwritten.
        DeviceGridState(info.gridState).writeToPrefs(context, true)

        val dbController = ModelDbController(context)
        RestoreDbTask.performRestore(context, dbController)
    }

    private suspend fun readZip(handlers: Map<String, suspend (InputStream) -> Unit>) {
        withContext(Dispatchers.IO) {
            suspend fun consume(inStream: InputStream) {
                ZipInputStream(inStream).use { zipIs ->
                    while (true) {
                        val entry = zipIs.nextEntry ?: break
                        handlers[entry.name]?.invoke(zipIs)
                    }
                }
            }
            if (backupData != null) {
                consume(backupData.inputStream())
            } else {
                val backupUri = requireNotNull(uri)
                val pfd = context.contentResolver.openFileDescriptor(backupUri, "r")!!
                pfd.use {
                    consume(FileInputStream(it.fileDescriptor))
                }
            }
        }
    }

    companion object {
        private const val BACKUP_VERSION = 1
        private const val PREFS_FILE_NAME = "${LauncherFiles.SHARED_PREFERENCES_KEY}.xml"
        private const val PREFS_DB_FILE_NAME = "preferences"
        private const val PREFS_DATASTORE_FILE_NAME = "preferences.preferences_pb"

        const val INFO_FILE_NAME = "info.pb"
        const val WALLPAPER_FILE_NAME = "wallpaper.png"
        const val SCREENSHOT_FILE_NAME = "screenshot.png"
        const val LAUNCHER_DB_FILE_NAME = "launcher.db"
        const val RESTORED_DB_FILE_NAME = "restored.db"

        const val INCLUDE_LAYOUT_AND_SETTINGS = 1 shl 0
        const val INCLUDE_WALLPAPER = 1 shl 1

        const val MIME_TYPE = "application/zip"
        val EXTRA_MIME_TYPES = arrayOf(MIME_TYPE, "application/x-zip", "application/octet-stream")

        val contentOptions = listOf(
            INCLUDE_LAYOUT_AND_SETTINGS to R.string.backup_content_layout_and_settings,
            INCLUDE_WALLPAPER to R.string.backup_content_wallpaper,
        )

        fun generateBackupFileName(): String {
            val fileName = "Lawnchair_Backup ${SimpleDateFormat.getDateTimeInstance().format(Date())}"
            return "$fileName.lawnchairbackup"
        }

        suspend fun createQrTransfer(context: Context, screenshotBitmap: Bitmap? = null): ByteArray = withContext(Dispatchers.IO) {
            val idp = LauncherAppState.getIDP(context)
            val summary = readLayoutSummary(context)
            val info = BackupInfo.newBuilder()
                .setLawnchairVersion(BuildConfig.VERSION_CODE)
                .setBackupVersion(BACKUP_VERSION)
                .setCreatedAt(Timestamp.newBuilder().setSeconds(System.currentTimeMillis() / 1000))
                .setContents(INCLUDE_LAYOUT_AND_SETTINGS)
                .setGridState(DeviceGridState(idp).toProtoMessage())
                .setAppCount(summary.appCount)
                .addAllWidgets(summary.widgets)
                .apply {
                    if (screenshotBitmap != null) {
                        previewWidth = screenshotBitmap.width
                        previewHeight = screenshotBitmap.height
                    }
                }
                .build()

            ByteArrayOutputStream().use { bytes ->
                ZipOutputStream(bytes).use { out ->
                    out.putNextEntry(ZipEntry(INFO_FILE_NAME))
                    info.writeTo(out)
                    if (screenshotBitmap != null) {
                        out.putNextEntry(ZipEntry(SCREENSHOT_FILE_NAME))
                        screenshotBitmap.compress(Bitmap.CompressFormat.PNG, 85, out)
                    }
                    getFiles(context, forRestore = false).forEach { (name, file) ->
                        if (file.exists()) {
                            out.putNextEntry(ZipEntry(name))
                            file.inputStream().use { it.copyTo(out) }
                        }
                    }
                }
                bytes.toByteArray()
            }
        }

        fun getFiles(context: Context, forRestore: Boolean): Map<String, File> {
            return mapOf(
                LAUNCHER_DB_FILE_NAME to launcherDbFile(context, forRestore),
                PREFS_FILE_NAME to prefsFile(context),
                PREFS_DB_FILE_NAME to prefsDbFile(context),
                PREFS_DATASTORE_FILE_NAME to prefsDataStoreFile(context),
                "widget_stacks.json" to File(context.filesDir, "widget_stacks.json"),
            )
        }

        @SuppressLint("MissingPermission")
        suspend fun create(context: Context, contents: Int, screenshotBitmap: Bitmap, fileUri: Uri) {
            val idp = LauncherAppState.getIDP(context)
            val summary = readLayoutSummary(context)
            val createdAt = Timestamp.newBuilder()
                .setSeconds(System.currentTimeMillis() / 1000)
            val colorHints = WallpaperManagerCompat.INSTANCE.get(context).wallpaperColors?.colorHints ?: 0
            val wallpaperSupportsDarkText = (colorHints and WallpaperColorsCompat.HINT_SUPPORTS_DARK_TEXT) != 0
            val info = BackupInfo.newBuilder()
                .setLawnchairVersion(BuildConfig.VERSION_CODE)
                .setBackupVersion(BACKUP_VERSION)
                .setCreatedAt(createdAt)
                .setContents(contents)
                .setGridState(DeviceGridState(idp).toProtoMessage())
                .setPreviewWidth(screenshotBitmap.width)
                .setPreviewHeight(screenshotBitmap.height)
                .setPreviewDarkText(wallpaperSupportsDarkText)
                .setAppCount(summary.appCount)
                .addAllWidgets(summary.widgets)
                .build()

            val pfd = context.contentResolver.openFileDescriptor(fileUri, "w")!!
            withContext(Dispatchers.IO) {
                pfd.use {
                    ZipOutputStream(FileOutputStream(pfd.fileDescriptor).buffered()).use { out ->
                        out.putNextEntry(ZipEntry(INFO_FILE_NAME))
                        info.writeTo(out)

                        if (contents.hasFlag(INCLUDE_WALLPAPER)) {
                            val wallpaperManager = WallpaperManager.getInstance(context)
                            val wallpaperBitmap = wallpaperManager.drawable?.toBitmap()
                            if (wallpaperBitmap != null) {
                                out.putNextEntry(ZipEntry(WALLPAPER_FILE_NAME))
                                wallpaperBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                            }
                        }
                        if (contents.hasFlag(INCLUDE_LAYOUT_AND_SETTINGS)) {
                            out.putNextEntry(ZipEntry(SCREENSHOT_FILE_NAME))
                            screenshotBitmap.compress(Bitmap.CompressFormat.PNG, 85, out)
                        }

                        getFiles(context, forRestore = false).entries.forEach {
                            if (!it.value.exists()) return@forEach
                            out.putNextEntry(ZipEntry(it.key))
                            it.value.inputStream().use { input -> input.copyTo(out) }
                        }
                    }
                }
            }
        }

        private data class LayoutSummary(
            val appCount: Int,
            val widgets: List<app.lawnchair.LawnchairProto.WidgetInfo>,
        )

        private suspend fun readLayoutSummary(context: Context): LayoutSummary = withContext(Dispatchers.IO) {
            val database = launcherDbFile(context, forRestore = false)
            if (!database.exists()) return@withContext LayoutSummary(0, emptyList())
            runCatching {
                SQLiteDatabase.openDatabase(database.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    val appCount = db.rawQuery(
                        "SELECT COUNT(*) FROM ${LauncherSettings.Favorites.TABLE_NAME} WHERE ${LauncherSettings.Favorites.ITEM_TYPE} IN (?, ?, ?)",
                        arrayOf(
                            LauncherSettings.Favorites.ITEM_TYPE_APPLICATION.toString(),
                            LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT.toString(),
                            LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT.toString(),
                        ),
                    ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
                    val widgets = mutableListOf<app.lawnchair.LawnchairProto.WidgetInfo>()
                    db.rawQuery(
                        "SELECT ${LauncherSettings.Favorites.APPWIDGET_PROVIDER} FROM ${LauncherSettings.Favorites.TABLE_NAME} WHERE ${LauncherSettings.Favorites.ITEM_TYPE} IN (?, ?)",
                        arrayOf(
                            LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET.toString(),
                            LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET.toString(),
                        ),
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            val provider = cursor.getString(0) ?: continue
                            val packageName = android.content.ComponentName.unflattenFromString(provider)?.packageName
                            val label = runCatching {
                                packageName?.let { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(it, 0)).toString() }
                            }.getOrNull() ?: provider
                            widgets += app.lawnchair.LawnchairProto.WidgetInfo.newBuilder()
                                .setProvider(provider)
                                .setLabel(label)
                                .build()
                        }
                    }
                    LayoutSummary(appCount, widgets)
                }
            }.getOrDefault(LayoutSummary(0, emptyList()))
        }

        private fun launcherDbFile(context: Context, forRestore: Boolean): File {
            val dbName = if (forRestore) RESTORED_DB_FILE_NAME else LauncherAppState.getIDP(context).dbFile
            return context.getDatabasePath(dbName)
        }

        private fun prefsFile(context: Context): File {
            val dir = context.cacheDir.parent
            return File(dir, "shared_prefs/$PREFS_FILE_NAME")
        }

        private fun prefsDbFile(context: Context): File {
            return context.getDatabasePath(PREFS_DB_FILE_NAME)
        }

        private fun prefsDataStoreFile(context: Context): File {
            return File(context.filesDir, "datastore/${PREFS_DATASTORE_FILE_NAME}")
        }
    }
}
