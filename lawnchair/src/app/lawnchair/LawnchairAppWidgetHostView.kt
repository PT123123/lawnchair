package app.lawnchair

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Color
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.RemoteViews
import app.lawnchair.smartspace.SmartspaceAppWidgetProvider
import app.lawnchair.widget.WidgetStackRegistry
import com.android.launcher3.R
import com.android.launcher3.util.Themes
import com.android.launcher3.widget.LauncherAppWidgetHostView

class LawnchairAppWidgetHostView @JvmOverloads constructor(
    context: Context,
    private var previewMode: Boolean = false,
) : LauncherAppWidgetHostView(context) {

    private var customView: ViewGroup? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var stackSwipeIntercepted = false
    private var stackIndex = 0
    private var stackCount = 0
    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo) {
        inflateCustomView(info)
        super.setAppWidget(appWidgetId, info)
    }

    fun disablePreviewMode() {
        previewMode = false
        inflateCustomView(appWidgetInfo)
    }

    private fun inflateCustomView(info: AppWidgetProviderInfo) {
        customView = inflateCustomView(context, info, previewMode)
        if (customView == null) {
            return
        }
        customView!!.setOnLongClickListener(this)
        removeAllViews()
        addView(customView, MATCH_PARENT, MATCH_PARENT)
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        if (customView != null) return
        super.updateAppWidget(remoteViews)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        WidgetStackRegistry.registerView(this)
    }

    override fun onDetachedFromWindow() {
        WidgetStackRegistry.unregisterView(this)
        super.onDetachedFromWindow()
    }

    fun setStackIndicator(index: Int, count: Int) {
        stackIndex = index
        stackCount = count
        invalidate()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!WidgetStackRegistry.isStackMember(
                (tag as? com.android.launcher3.model.data.LauncherAppWidgetInfo)?.id?.toLong() ?: return super.onInterceptTouchEvent(ev),
                context,
            )) return super.onInterceptTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                stackSwipeIntercepted = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (kotlin.math.abs(dx) > touchSlop && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                    stackSwipeIntercepted = true
                    return true
                }
            }
        }
        return stackSwipeIntercepted || super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!stackSwipeIntercepted) return super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            WidgetStackRegistry.onSwipe(this, event.x < downX)
            stackSwipeIntercepted = false
        } else if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            stackSwipeIntercepted = false
        }
        return true
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (stackCount < 2) return
        val label = "$stackIndex/$stackCount"
        indicatorPaint.color = 0x99000000.toInt()
        val textSize = 11f * resources.displayMetrics.density
        indicatorPaint.textSize = textSize
        indicatorPaint.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        val paddingX = 7f * resources.displayMetrics.density
        val paddingY = 4f * resources.displayMetrics.density
        val width = indicatorPaint.measureText(label) + paddingX * 2
        val height = textSize + paddingY * 2
        val left = (measuredWidth - width) / 2f
        val top = measuredHeight - height - 8f * resources.displayMetrics.density
        indicatorPaint.style = Paint.Style.FILL
        canvas.drawRoundRect(RectF(left, top, left + width, top + height), height / 2, height / 2, indicatorPaint)
        indicatorPaint.color = Color.WHITE
        indicatorPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(label, measuredWidth / 2f, top + paddingY + textSize * .82f, indicatorPaint)
        indicatorPaint.textAlign = Paint.Align.LEFT
    }

    override fun getDefaultView(): View {
        if (customView != null) return getEmptyView()
        return super.getDefaultView()
    }

    override fun getErrorView(): View {
        if (customView != null) return getEmptyView()
        return super.getErrorView()
    }

    private fun getEmptyView(): View {
        return View(context)
    }

    companion object {

        private val customLayouts = mapOf(
            SmartspaceAppWidgetProvider.componentName to R.layout.smartspace_widget,
        )

        @JvmStatic
        fun inflateCustomView(context: Context, info: AppWidgetProviderInfo, previewMode: Boolean): ViewGroup? {
            val layoutId = customLayouts[info.provider] ?: return null

            val inflationContext = if (previewMode) Themes.createWidgetPreviewContext(context) else context
            return LayoutInflater.from(inflationContext)
                .inflate(layoutId, null, false) as ViewGroup
        }
    }
}
