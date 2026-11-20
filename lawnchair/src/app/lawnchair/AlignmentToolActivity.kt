package app.lawnchair

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ContentValues
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import app.lawnchair.widget.LawnchairClockWidgetProvider
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.util.Executors
import com.android.launcher3.widget.util.WidgetSizes

class AlignmentToolActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra("widgetId", -1)
        val manager = AppWidgetManager.getInstance(this)
        val mode = intent.getStringExtra("mode")
        if (mode == "updateClock" && widgetId > 0) {
            LawnchairClockWidgetProvider().onUpdate(this, manager, intArrayOf(widgetId))
            Log.i("LCWIDGET", "updated=$widgetId")
            return finish()
        }
        if (mode == "createClock") {
            val host = AppWidgetHost(this, 1024)
            val newId = host.allocateAppWidgetId()
            val provider = ComponentName(this, LawnchairClockWidgetProvider::class.java)
            val bound = manager.bindAppWidgetIdIfAllowed(newId, provider)
            if (bound) {
                LawnchairClockWidgetProvider().onUpdate(this, manager, intArrayOf(newId))
            }
            Log.i("LCWIDGET", "allocated=$newId bound=$bound provider=$provider")
            return finish()
        }
        if (mode == "bindOppoHomeWidgets") {
            val host = AppWidgetHost(this, 1024)
            val providers = listOf(
                Triple(
                    ComponentName(
                        "com.coloros.alarmclock",
                        "com.coloros.alarmclock.widget.DigitalAppWidgetProvider",
                    ),
                    3,
                    1,
                ),
                Triple(
                    ComponentName(
                        "com.coloros.alarmclock",
                        "com.coloros.widget.smallweather.OppoWeatherSingle",
                    ),
                    2,
                    1,
                ),
            )
            providers.forEach { (provider, spanX, spanY) ->
                val newId = host.allocateAppWidgetId()
                val bound = manager.bindAppWidgetIdIfAllowed(newId, provider)
                if (bound) {
                    WidgetSizes.getWidgetSizeOptions(this, provider, spanX, spanY)?.let {
                        manager.updateAppWidgetOptions(newId, it)
                    }
                }
                Log.i("LCWIDGET", "allocated=$newId bound=$bound provider=$provider span=${spanX}x$spanY")
            }
            return finish()
        }
        if (mode == "applyOppoNativeLayout") {
            val clockWidgetId = intent.getIntExtra("clockWidgetId", -1)
            val weatherWidgetId = intent.getIntExtra("weatherWidgetId", -1)
            val oldClockWidgetId = intent.getIntExtra("oldClockWidgetId", -1)
            val oldClockRowId = intent.getIntExtra("oldClockRowId", -1)
            val oldWeatherWidgetId = intent.getIntExtra("oldWeatherWidgetId", -1)
            val oldWeatherRowId = intent.getIntExtra("oldWeatherRowId", -1)
            if (clockWidgetId <= 0 || weatherWidgetId <= 0) {
                Log.e("LCWIDGET", "refusing layout update: invalid widget or row ids")
                return finish()
            }
            val model = LauncherAppState.getInstance(this).model
            Executors.MODEL_EXECUTOR.execute {
                val db = model.modelDbController
                val clockProvider = ComponentName(
                    "com.coloros.alarmclock",
                    "com.coloros.alarmclock.widget.DigitalAppWidgetProvider",
                )
                val weatherProvider = ComponentName(
                    "com.coloros.alarmclock",
                    "com.coloros.widget.smallweather.OppoWeatherSingle",
                )
                manager.updateAppWidgetOptions(
                    clockWidgetId,
                    WidgetSizes.getWidgetSizeOptions(this, clockProvider, 3, 1)!!,
                )
                manager.updateAppWidgetOptions(
                    weatherWidgetId,
                    WidgetSizes.getWidgetSizeOptions(this, weatherProvider, 2, 1)!!,
                )
                val clockValues = ContentValues().apply {
                    put(Favorites.TITLE, "OPPO数字时钟")
                    put(Favorites.APPWIDGET_ID, clockWidgetId)
                    put(Favorites.APPWIDGET_PROVIDER, clockProvider.flattenToString())
                    put(Favorites.CONTAINER, Favorites.CONTAINER_DESKTOP)
                    put(Favorites.SCREEN, 1)
                    put(Favorites.CELLX, 0)
                    put(Favorites.CELLY, 0)
                    put(Favorites.SPANX, 3)
                    put(Favorites.SPANY, 1)
                    put(Favorites.ITEM_TYPE, Favorites.ITEM_TYPE_APPWIDGET)
                }
                val clockRowId = if (oldClockRowId > 0) {
                    if (db.update(clockValues, "${Favorites._ID}=?", arrayOf(oldClockRowId.toString())) > 0) {
                        oldClockRowId
                    } else {
                        clockValues.put(Favorites._ID, db.generateNewItemId())
                        db.insert(clockValues)
                    }
                } else {
                    clockValues.put(Favorites._ID, db.generateNewItemId())
                    db.insert(clockValues)
                }
                val weatherValues = ContentValues().apply {
                    putNull(Favorites.TITLE)
                    putNull(Favorites.INTENT)
                    put(Favorites.CONTAINER, Favorites.CONTAINER_DESKTOP)
                    put(Favorites.SCREEN, 1)
                    put(Favorites.CELLX, 3)
                    put(Favorites.CELLY, 0)
                    put(Favorites.SPANX, 2)
                    put(Favorites.SPANY, 1)
                    put(Favorites.ITEM_TYPE, Favorites.ITEM_TYPE_APPWIDGET)
                    put(Favorites.APPWIDGET_ID, weatherWidgetId)
                    put(Favorites.APPWIDGET_PROVIDER, weatherProvider.flattenToString())
                    put(Favorites.PROFILE_ID, 0)
                    put(Favorites.APPWIDGET_SOURCE, -1)
                }
                val weatherRowId = if (oldWeatherRowId > 0) {
                    if (db.update(weatherValues, "${Favorites._ID}=?", arrayOf(oldWeatherRowId.toString())) > 0) {
                        oldWeatherRowId
                    } else {
                        weatherValues.put(Favorites._ID, db.generateNewItemId())
                        db.insert(weatherValues)
                    }
                } else {
                    weatherValues.put(Favorites._ID, db.generateNewItemId())
                    db.insert(weatherValues)
                }
                if (clockRowId > 0 && weatherRowId > 0) {
                    if (oldClockWidgetId > 0 && oldClockWidgetId != clockWidgetId) {
                        AppWidgetHost(this, 1024).deleteAppWidgetId(oldClockWidgetId)
                    }
                    if (oldWeatherWidgetId > 0 && oldWeatherWidgetId != weatherWidgetId) {
                        AppWidgetHost(this, 1024).deleteAppWidgetId(oldWeatherWidgetId)
                    }
                    Log.i("LCWIDGET", "native layout applied clock=$clockWidgetId weather=$weatherWidgetId oldWidgets=$oldClockWidgetId/$oldWeatherWidgetId clockRow=$clockRowId weatherRow=$weatherRowId positions=clock-left/weather-right")
                    Executors.MAIN_EXECUTOR.execute {
                        model.forceReload()
                        finish()
                    }
                } else {
                    Log.e("LCWIDGET", "native layout update incomplete clockRow=$clockRowId weatherRow=$weatherRowId")
                    Executors.MAIN_EXECUTOR.execute { finish() }
                }
            }
            return
        }
        if (widgetId > 0) {
            val options = manager.getAppWidgetOptions(widgetId)
            if (mode != null) {
                val profile = LauncherAppState.getIDP(this).getDeviceProfile(this)
                val size = WidgetSizes.getWidgetSizePx(profile, 2, 2)
                val density = resources.displayMetrics.density
                val widthDp = size.width / density
                val heightDp = size.height / density
                val reportedHeight = if (mode == "square") widthDp else heightDp
                val sizes = arrayListOf(SizeF(widthDp, reportedHeight))
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp.toInt())
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp.toInt())
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, reportedHeight.toInt())
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, reportedHeight.toInt())
                options.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, sizes)
                manager.updateAppWidgetOptions(widgetId, options)
            }
            val updated = manager.getAppWidgetOptions(widgetId)
            val sizes = updated.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            Log.i(
                "LCWIDGET",
                "id=$widgetId mode=$mode width=${updated.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)}..${updated.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)} " +
                    "height=${updated.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)}..${updated.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)} sizes=$sizes",
            )
        }
        finish()
    }
}
