package app.lawnchair.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.widget.RemoteViews
import com.android.launcher3.R
import java.text.DateFormat
import java.util.Calendar
import java.util.Locale

/** Common implementation for the additional launcher-owned glance and shortcut widgets. */
open class LawnchairExtraWidgetProvider(private val widgetKey: String) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val spec = extraWidgetSpecs.getValue(widgetKey)
        appWidgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_lawnchair_extra)
            views.setTextViewText(R.id.widget_extra_title, context.getString(spec.title))
            views.setTextViewText(R.id.widget_extra_value, spec.value(context))
            views.setTextViewText(R.id.widget_extra_detail, context.getString(spec.detail))
            views.setOnClickPendingIntent(
                R.id.widget_extra_root,
                PendingIntent.getActivity(
                    context,
                    id * 8 + 7,
                    safeIntent(context, spec.intent(context)),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            manager.updateAppWidget(id, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in setOf(Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_LOCALE_CHANGED, Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, ConnectivityManager.CONNECTIVITY_ACTION)) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, javaClass))
            if (ids.isNotEmpty()) onUpdate(context, manager, ids)
        }
    }
}

private data class ExtraWidgetSpec(
    val title: Int,
    val detail: Int,
    val value: (Context) -> String,
    val intent: (Context) -> Intent,
)

private val extraWidgetSpecs = mapOf(
    "date" to ExtraWidgetSpec(R.string.widget_extra_date_name, R.string.widget_extra_date_detail,
        { DateFormat.getDateInstance(DateFormat.FULL, Locale.getDefault()).format(Calendar.getInstance().time) },
        { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR) }),
    "week" to ExtraWidgetSpec(R.string.widget_extra_week_name, R.string.widget_extra_week_detail,
        { "W${Calendar.getInstance().get(Calendar.WEEK_OF_YEAR)}" },
        { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR) }),
    "alarm" to shortcut(R.string.widget_extra_alarm_name, R.string.widget_extra_alarm_detail, "◷", AlarmClock.ACTION_SHOW_ALARMS),
    "timer" to shortcut(R.string.widget_extra_timer_name, R.string.widget_extra_timer_detail, "⌛", AlarmClock.ACTION_SET_TIMER),
    "calculator" to shortcut(R.string.widget_extra_calculator_name, R.string.widget_extra_calculator_detail, "＋", "android.intent.action.MAIN", Intent.CATEGORY_APP_CALCULATOR),
    "browser" to shortcut(R.string.widget_extra_browser_name, R.string.widget_extra_browser_detail, "◎", "android.intent.action.MAIN", Intent.CATEGORY_APP_BROWSER),
    "files" to ExtraWidgetSpec(R.string.widget_extra_files_name, R.string.widget_extra_files_detail, { "▤" },
        { Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*") }),
    "downloads" to ExtraWidgetSpec(R.string.widget_extra_downloads_name, R.string.widget_extra_downloads_detail, { "↓" },
        { Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse("content://downloads/my_downloads"), "vnd.android.document/directory") }),
    "contacts" to shortcut(R.string.widget_extra_contacts_name, R.string.widget_extra_contacts_detail, "♙", "android.intent.action.MAIN", Intent.CATEGORY_APP_CONTACTS),
    "calendar" to shortcut(R.string.widget_extra_calendar_name, R.string.widget_extra_calendar_detail, "▦", "android.intent.action.MAIN", Intent.CATEGORY_APP_CALENDAR),
    "event" to ExtraWidgetSpec(R.string.widget_extra_event_name, R.string.widget_extra_event_detail, { "+" },
        { Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI) }),
    "music" to shortcut(R.string.widget_extra_music_name, R.string.widget_extra_music_detail, "♫", "android.intent.action.MAIN", Intent.CATEGORY_APP_MUSIC),
    "maps" to shortcut(R.string.widget_extra_maps_name, R.string.widget_extra_maps_detail, "⌖", "android.intent.action.MAIN", Intent.CATEGORY_APP_MAPS),
    "wifi" to settings(R.string.widget_extra_wifi_name, R.string.widget_extra_wifi_detail, "⌁", "android.settings.WIFI_SETTINGS"),
    "bluetooth" to settings(R.string.widget_extra_bluetooth_name, R.string.widget_extra_bluetooth_detail, "ᛒ", Settings.ACTION_BLUETOOTH_SETTINGS),
    "location" to settings(R.string.widget_extra_location_name, R.string.widget_extra_location_detail, "⌖", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
    "display" to settings(R.string.widget_extra_display_name, R.string.widget_extra_display_detail, "☼", Settings.ACTION_DISPLAY_SETTINGS),
    "sound" to settings(R.string.widget_extra_sound_name, R.string.widget_extra_sound_detail, "♫", Settings.ACTION_SOUND_SETTINGS),
    "notifications" to settings(R.string.widget_extra_notifications_name, R.string.widget_extra_notifications_detail, "♧", "android.settings.NOTIFICATION_SETTINGS"),
    "dnd" to settings(R.string.widget_extra_dnd_name, R.string.widget_extra_dnd_detail, "◐", "android.settings.ZEN_MODE_SETTINGS"),
    "accessibility" to settings(R.string.widget_extra_accessibility_name, R.string.widget_extra_accessibility_detail, "◉", Settings.ACTION_ACCESSIBILITY_SETTINGS),
    "battery_saver" to settings(R.string.widget_extra_battery_saver_name, R.string.widget_extra_battery_saver_detail, "ϟ", Settings.ACTION_BATTERY_SAVER_SETTINGS),
    "apps" to settings(R.string.widget_extra_apps_name, R.string.widget_extra_apps_detail, "▦", Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
    "security" to settings(R.string.widget_extra_security_name, R.string.widget_extra_security_detail, "◇", Settings.ACTION_SECURITY_SETTINGS),
    "privacy" to settings(R.string.widget_extra_privacy_name, R.string.widget_extra_privacy_detail, "◈", "android.settings.PRIVACY_SETTINGS"),
    "vpn" to settings(R.string.widget_extra_vpn_name, R.string.widget_extra_vpn_detail, "⇄", Settings.ACTION_VPN_SETTINGS),
    "hotspot" to settings(R.string.widget_extra_hotspot_name, R.string.widget_extra_hotspot_detail, "⌁", Settings.ACTION_TETHER_SETTINGS),
    "nfc" to settings(R.string.widget_extra_nfc_name, R.string.widget_extra_nfc_detail, "N", "android.settings.NFC_SETTINGS"),
    "cast" to settings(R.string.widget_extra_cast_name, R.string.widget_extra_cast_detail, "▣", "android.settings.CAST_SETTINGS"),
    "wallpaper" to ExtraWidgetSpec(R.string.widget_extra_wallpaper_name, R.string.widget_extra_wallpaper_detail, { "▧" },
        { Intent(Intent.ACTION_SET_WALLPAPER) }),
    "launcher" to ExtraWidgetSpec(R.string.widget_extra_launcher_name, R.string.widget_extra_launcher_detail, { "⌂" },
        { Intent(Settings.ACTION_SETTINGS) }),
    "device" to ExtraWidgetSpec(R.string.widget_extra_device_name, R.string.widget_extra_device_detail,
        { Build.MODEL ?: Build.DEVICE }, { Intent(Settings.ACTION_DEVICE_INFO_SETTINGS) }),
    "memory" to ExtraWidgetSpec(R.string.widget_extra_memory_name, R.string.widget_extra_memory_detail,
        { context ->
            val info = ActivityManager.MemoryInfo()
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
            "${info.availMem / (1024 * 1024)} MB"
        }, { Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) }),
    "network" to ExtraWidgetSpec(R.string.widget_extra_network_name, R.string.widget_extra_network_detail,
        { context ->
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val capabilities = manager.activeNetwork?.let(manager::getNetworkCapabilities)
            when {
                capabilities == null -> context.getString(R.string.widget_extra_network_offline)
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> context.getString(R.string.widget_extra_network_wifi)
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> context.getString(R.string.widget_extra_network_mobile)
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> context.getString(R.string.widget_extra_network_ethernet)
                else -> context.getString(R.string.widget_extra_network_connected)
            }
        }, { Intent(Settings.ACTION_WIRELESS_SETTINGS) }),
)

private fun shortcut(title: Int, detail: Int, symbol: String, action: String, category: String? = null) =
    ExtraWidgetSpec(title, detail, { symbol }, { Intent(action).apply { category?.let { addCategory(it) } } })

private fun settings(title: Int, detail: Int, symbol: String, action: String) =
    ExtraWidgetSpec(title, detail, { symbol }, { Intent(action) })

private fun safeIntent(context: Context, intent: Intent): Intent =
    if (intent.resolveActivity(context.packageManager) != null) intent else Intent(Settings.ACTION_SETTINGS)

class LawnchairDateWidgetProvider : LawnchairExtraWidgetProvider("date")
class LawnchairWeekWidgetProvider : LawnchairExtraWidgetProvider("week")
class LawnchairAlarmWidgetProvider : LawnchairExtraWidgetProvider("alarm")
class LawnchairTimerWidgetProvider : LawnchairExtraWidgetProvider("timer")
class LawnchairCalculatorWidgetProvider : LawnchairExtraWidgetProvider("calculator")
class LawnchairBrowserWidgetProvider : LawnchairExtraWidgetProvider("browser")
class LawnchairFilesWidgetProvider : LawnchairExtraWidgetProvider("files")
class LawnchairDownloadsWidgetProvider : LawnchairExtraWidgetProvider("downloads")
class LawnchairContactsWidgetProvider : LawnchairExtraWidgetProvider("contacts")
class LawnchairCalendarWidgetProvider : LawnchairExtraWidgetProvider("calendar")
class LawnchairEventWidgetProvider : LawnchairExtraWidgetProvider("event")
class LawnchairMusicWidgetProvider : LawnchairExtraWidgetProvider("music")
class LawnchairMapsWidgetProvider : LawnchairExtraWidgetProvider("maps")
class LawnchairWifiWidgetProvider : LawnchairExtraWidgetProvider("wifi")
class LawnchairBluetoothWidgetProvider : LawnchairExtraWidgetProvider("bluetooth")
class LawnchairLocationWidgetProvider : LawnchairExtraWidgetProvider("location")
class LawnchairDisplayWidgetProvider : LawnchairExtraWidgetProvider("display")
class LawnchairSoundWidgetProvider : LawnchairExtraWidgetProvider("sound")
class LawnchairNotificationsWidgetProvider : LawnchairExtraWidgetProvider("notifications")
class LawnchairDndWidgetProvider : LawnchairExtraWidgetProvider("dnd")
class LawnchairAccessibilityWidgetProvider : LawnchairExtraWidgetProvider("accessibility")
class LawnchairBatterySaverWidgetProvider : LawnchairExtraWidgetProvider("battery_saver")
class LawnchairAppsWidgetProvider : LawnchairExtraWidgetProvider("apps")
class LawnchairSecurityWidgetProvider : LawnchairExtraWidgetProvider("security")
class LawnchairPrivacyWidgetProvider : LawnchairExtraWidgetProvider("privacy")
class LawnchairVpnWidgetProvider : LawnchairExtraWidgetProvider("vpn")
class LawnchairHotspotWidgetProvider : LawnchairExtraWidgetProvider("hotspot")
class LawnchairNfcWidgetProvider : LawnchairExtraWidgetProvider("nfc")
class LawnchairCastWidgetProvider : LawnchairExtraWidgetProvider("cast")
class LawnchairWallpaperWidgetProvider : LawnchairExtraWidgetProvider("wallpaper")
class LawnchairSettingsWidgetProvider : LawnchairExtraWidgetProvider("launcher")
class LawnchairDeviceWidgetProvider : LawnchairExtraWidgetProvider("device")
class LawnchairMemoryWidgetProvider : LawnchairExtraWidgetProvider("memory")
class LawnchairNetworkWidgetProvider : LawnchairExtraWidgetProvider("network")
