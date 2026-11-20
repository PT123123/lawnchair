package app.lawnchair.widget

import android.app.PendingIntent
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetHost
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.Formatter
import android.widget.RemoteViews
import com.android.launcher3.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LawnchairClockWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_lawnchair_clock)
            views.setTextViewText(
                R.id.widget_clock_date,
                SimpleDateFormat("M月d日 EEE", Locale.SIMPLIFIED_CHINESE).format(Date()),
            )
            views.setTextViewText(
                R.id.widget_clock_weather_temp,
                context.getSharedPreferences("lawnchair_widget_weather", Context.MODE_PRIVATE)
                    .getString("temperature", "24°"),
            )
            views.setOnClickPendingIntent(
                R.id.widget_clock_root,
                activityIntent(context, id, 0, Intent(AlarmClock.ACTION_SHOW_ALARMS)),
            )
            manager.updateAppWidget(id, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in setOf(Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_LOCALE_CHANGED)) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, javaClass))
            if (ids.isNotEmpty()) onUpdate(context, manager, ids)
        }
    }
}

class LawnchairQuickActionsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_lawnchair_quick_actions)
            val actions = listOf(
                R.id.widget_action_calendar to Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR),
                R.id.widget_action_clock to Intent(AlarmClock.ACTION_SHOW_ALARMS),
                R.id.widget_action_camera to Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                R.id.widget_action_settings to Intent(Settings.ACTION_SETTINGS),
            )
            actions.forEachIndexed { index, (viewId, intent) ->
                views.setOnClickPendingIntent(viewId, activityIntent(context, id, index + 1, intent))
            }
            manager.updateAppWidget(id, views)
        }
    }
}

class LawnchairBatteryWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val battery = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
        val percent = if (level >= 0) (level * 100 / scale).coerceIn(0, 100) else 0
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        appWidgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_lawnchair_battery)
            views.setTextViewText(R.id.widget_battery_percent, "$percent%")
            views.setTextViewText(
                R.id.widget_battery_status,
                context.getString(if (charging) R.string.widget_battery_charging else R.string.widget_battery_remaining),
            )
            views.setProgressBar(R.id.widget_battery_progress, 100, percent, false)
            views.setOnClickPendingIntent(
                R.id.widget_battery_root,
                activityIntent(context, id, 0, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)),
            )
            manager.updateAppWidget(id, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_POWER_CONNECTED || intent.action == Intent.ACTION_POWER_DISCONNECTED) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, javaClass))
            if (ids.isNotEmpty()) onUpdate(context, manager, ids)
        }
    }
}

class LawnchairStorageWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val stats = StatFs(Environment.getDataDirectory().path)
        val total = stats.totalBytes.coerceAtLeast(1L)
        val available = stats.availableBytes.coerceIn(0L, total)
        val usedPercent = (((total - available) * 100) / total).toInt().coerceIn(0, 100)
        appWidgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_lawnchair_storage)
            views.setTextViewText(R.id.widget_storage_available, context.getString(R.string.widget_storage_available_value, Formatter.formatFileSize(context, available)))
            views.setTextViewText(R.id.widget_storage_total, context.getString(R.string.widget_storage_total_value, Formatter.formatFileSize(context, total)))
            views.setProgressBar(R.id.widget_storage_progress, 100, usedPercent, false)
            views.setOnClickPendingIntent(
                R.id.widget_storage_root,
                activityIntent(context, id, 0, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)),
            )
            manager.updateAppWidget(id, views)
        }
    }
}

class LawnchairNoteWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id -> updateWidget(context, id) }
    }

    companion object {
        fun updateWidget(context: Context, appWidgetId: Int) {
            val note = context.getSharedPreferences("lawnchair_notes", Context.MODE_PRIVATE)
                .getString(appWidgetId.toString(), null)
                ?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.widget_note_empty)
            val views = RemoteViews(context.packageName, R.layout.widget_lawnchair_note)
            views.setTextViewText(R.id.widget_note_text, note)
            views.setOnClickPendingIntent(
                R.id.widget_note_root,
                PendingIntent.getActivity(
                    context,
                    appWidgetId * 8 + 6,
                    Intent(context, LawnchairNoteEditActivity::class.java)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, views)
        }
    }
}

class LawnchairNoteEditActivity : Activity() {
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContentView(R.layout.activity_lawnchair_note_edit)
        val editText = findViewById<android.widget.EditText>(R.id.widget_note_editor)
        editText.setText(getSharedPreferences("lawnchair_notes", MODE_PRIVATE).getString(appWidgetId.toString(), "").orEmpty())
        findViewById<android.widget.TextView>(R.id.widget_note_cancel).setOnClickListener { finish() }
        findViewById<android.widget.TextView>(R.id.widget_note_save).setOnClickListener {
            getSharedPreferences("lawnchair_notes", MODE_PRIVATE).edit()
                .putString(appWidgetId.toString(), editText.text.toString().trim())
                .apply()
            LawnchairNoteWidgetProvider.updateWidget(this, appWidgetId)
            finish()
        }
    }
}

private fun activityIntent(context: Context, widgetId: Int, actionIndex: Int, intent: Intent): PendingIntent {
    val launchIntent = if (intent.resolveActivity(context.packageManager) != null) intent else Intent(Settings.ACTION_SETTINGS)
    return PendingIntent.getActivity(
        context,
        widgetId * 8 + actionIndex,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
