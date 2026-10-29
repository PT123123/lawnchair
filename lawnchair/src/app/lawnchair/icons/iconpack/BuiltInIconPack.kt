/*
 * Copyright 2026, Lawnchair
 * SPDX-License-Identifier: Apache-2.0
 */

package app.lawnchair.icons.iconpack

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import app.lawnchair.icons.ClockMetadata
import app.lawnchair.icons.picker.IconEntry
import app.lawnchair.icons.picker.IconPickerCategory
import app.lawnchair.icons.picker.IconPickerItem
import app.lawnchair.icons.picker.IconType
import app.lawnchair.util.requireSystemService
import com.android.launcher3.R
import com.android.launcher3.pm.UserCache
import com.android.launcher3.util.ComponentKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** Fifty install-free icon styles. Each family has five color and shape variations. */
class BuiltInIconPack private constructor(
    context: Context,
    packageName: String,
    private val style: IconPackStyle,
) : IconPack(context, packageName) {

    override val label = context.resources.getStringArray(R.array.icon_pack_names)[style.index]

    private val appMap = UserCache.INSTANCE.get(context).userProfiles
        .flatMap { profile ->
            try {
                context.requireSystemService<LauncherApps>().getActivityList(null, profile)
            } catch (_: Throwable) {
                emptyList()
            }
        }
        .associateBy { ComponentKey(it.componentName, it.user) }

    init {
        startLoad()
    }

    override fun getIcon(componentName: ComponentName): IconEntry? {
        val key = appMap.keys.firstOrNull { it.componentName == componentName } ?: return null
        return IconEntry(packPackageName, key.toString(), IconType.Normal)
    }

    override fun getCalendar(componentName: ComponentName): IconEntry? = null
    override fun getClock(entry: IconEntry): ClockMetadata? = null
    override fun getCalendars() = mutableSetOf<ComponentName>()
    override fun getClocks() = mutableSetOf<ComponentName>()

    override fun getIcon(iconEntry: IconEntry, iconDpi: Int): Drawable? {
        val key = ComponentKey.fromString(iconEntry.name) ?: return null
        val activity = appMap[key] ?: return null
        val icon = activity.getIcon(iconDpi)
        val size = (iconDpi.takeIf { it > 0 } ?: context.resources.displayMetrics.densityDpi)
            .coerceAtLeast(72)
        return BitmapDrawable(context.resources, style.render(icon, size))
    }

    override fun loadInternal() = Unit

    override fun getAllIcons(): Flow<List<IconPickerCategory>> = flow {
        val items = appMap.map { (key, info) ->
            IconPickerItem(packPackageName, key.toString(), info.label.toString(), IconType.Normal)
        }
        emit(categorize(items))
    }.flowOn(Dispatchers.IO)

    companion object {
        private const val PACKAGE_PREFIX = "app.lawnchair.builtin.p"
        private val names = (1..50).map { "$PACKAGE_PREFIX${it.toString().padStart(2, '0')}" }

        // Preserve the three package IDs already shipped during development.
        const val MONO_PACKAGE = "app.lawnchair.builtin.mono"
        const val SOFT_PACKAGE = "app.lawnchair.builtin.soft"
        const val CIRCLE_PACKAGE = "app.lawnchair.builtin.circle"

        fun forPackage(context: Context, packageName: String): BuiltInIconPack? {
            val index = when (packageName) {
                MONO_PACKAGE -> 0
                SOFT_PACKAGE -> 5
                CIRCLE_PACKAGE -> 10
                else -> names.indexOf(packageName)
            }
            if (index !in 0..49) return null
            return BuiltInIconPack(context, packageName, IconPackStyle(index))
        }

        fun allPackages(): List<String> = names

        fun createPreview(context: Context, index: Int): Drawable {
            val source = context.getDrawable(R.drawable.ic_launcher_home)!!
            val size = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
            return BitmapDrawable(context.resources, IconPackStyle(index).render(source, size))
        }
    }
}

internal class IconPackStyle(val index: Int) {
    private val family = index / 5
    private val variant = index % 5
    private val colors = palettes[variant]

    fun render(source: Drawable, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val pad = size * 0.055f
        val frame = RectF(pad, pad, size - pad, size - pad)
        val radius = size * (0.19f + variant * 0.025f)

        when (family) {
            0 -> drawMono(source, canvas, paint, size)
            1 -> drawSoft(source, canvas, paint, size, frame, radius)
            2 -> drawCircle(source, canvas, paint, size)
            3 -> drawPixel(source, canvas, paint, size)
            4 -> drawNeon(source, canvas, paint, size, frame, radius)
            5 -> drawPaper(source, canvas, paint, size, frame, radius)
            6 -> drawGradient(source, canvas, paint, size, frame, radius)
            7 -> drawGlass(source, canvas, paint, size, frame, radius)
            8 -> drawGeometric(source, canvas, paint, size)
            else -> drawShape(source, canvas, paint, size)
        }
        return bitmap
    }

    private fun drawMono(source: Drawable, canvas: Canvas, paint: Paint, size: Int) {
        paint.color = colors[0]
        val pad = size * 0.055f
        canvas.drawRoundRect(pad, pad, size - pad, size - pad, size * 0.23f, size * 0.23f, paint)
        paint.colorFilter = android.graphics.PorterDuffColorFilter(colors[1], android.graphics.PorterDuff.Mode.SRC_IN)
        drawSource(source, canvas, size, 0.22f, paint)
        paint.colorFilter = null
    }

    private fun drawSoft(source: Drawable, canvas: Canvas, paint: Paint, size: Int, frame: RectF, radius: Float) {
        paint.color = colors[0]
        canvas.drawRoundRect(frame, radius, radius, paint)
        drawSource(source, canvas, size, 0.18f + variant * 0.015f)
    }

    private fun drawCircle(source: Drawable, canvas: Canvas, paint: Paint, size: Int) {
        paint.color = colors[0]
        canvas.drawCircle(size / 2f, size / 2f, size * 0.46f, paint)
        val iconScale = 0.66f + variant * 0.035f
        drawClipped(source, canvas, size, iconScale) { path -> path.addCircle(size / 2f, size / 2f, size * 0.43f, Path.Direction.CW) }
        paint.color = colors[1]
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * (0.025f + variant * 0.006f)
        canvas.drawCircle(size / 2f, size / 2f, size * 0.46f, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawPixel(source: Drawable, canvas: Canvas, paint: Paint, size: Int) {
        paint.color = colors[0]
        canvas.drawRect(size * 0.05f, size * 0.05f, size * 0.95f, size * 0.95f, paint)
        val low = (9 + variant * 2).coerceAtMost(size)
        val small = Bitmap.createBitmap(low, low, Bitmap.Config.ARGB_8888)
        val miniCanvas = Canvas(small)
        source.setBounds(0, 0, low, low)
        source.draw(miniCanvas)
        paint.isFilterBitmap = false
        val inset = size * (0.12f + variant * 0.015f)
        canvas.drawBitmap(small, null, RectF(inset, inset, size - inset, size - inset), paint)
        paint.isFilterBitmap = true
        small.recycle()
    }

    private fun drawNeon(source: Drawable, canvas: Canvas, paint: Paint, size: Int, frame: RectF, radius: Float) {
        paint.color = colors[0]
        canvas.drawRoundRect(frame, radius, radius, paint)
        paint.color = colors[1]
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * (0.035f + variant * 0.006f)
        canvas.drawRoundRect(frame.insetCopy(size * 0.035f), radius, radius, paint)
        paint.style = Paint.Style.FILL
        drawSource(source, canvas, size, 0.22f)
    }

    private fun drawPaper(source: Drawable, canvas: Canvas, paint: Paint, size: Int, frame: RectF, radius: Float) {
        paint.color = colors[0]
        canvas.drawRoundRect(frame, radius * 0.55f, radius * 0.55f, paint)
        paint.color = colors[1]
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.025f
        canvas.drawRoundRect(frame.insetCopy(size * 0.07f), radius * 0.4f, radius * 0.4f, paint)
        paint.style = Paint.Style.FILL
        drawSource(source, canvas, size, 0.2f)
    }

    private fun drawGradient(source: Drawable, canvas: Canvas, paint: Paint, size: Int, frame: RectF, radius: Float) {
        paint.shader = LinearGradient(frame.left, frame.top, frame.right, frame.bottom, colors[0], colors[1], Shader.TileMode.CLAMP)
        canvas.drawRoundRect(frame, radius, radius, paint)
        paint.shader = null
        drawSource(source, canvas, size, 0.19f)
    }

    private fun drawGlass(source: Drawable, canvas: Canvas, paint: Paint, size: Int, frame: RectF, radius: Float) {
        paint.color = colors[0]
        canvas.drawRoundRect(frame, radius, radius, paint)
        paint.color = colors[1]
        paint.alpha = 105
        canvas.drawRoundRect(frame.insetCopy(size * 0.09f), radius * 0.65f, radius * 0.65f, paint)
        paint.alpha = 255
        drawSource(source, canvas, size, 0.23f)
    }

    private fun drawGeometric(source: Drawable, canvas: Canvas, paint: Paint, size: Int) {
        paint.color = colors[0]
        val background = shapePath(size.toFloat(), variant)
        canvas.drawPath(background, paint)
        drawClipped(source, canvas, size, 0.66f + variant * 0.025f) { path ->
            path.addPath(shapePath(size * 0.84f, variant), size * 0.08f, size * 0.08f)
        }
        paint.color = colors[1]
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.025f
        canvas.drawPath(background, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawShape(source: Drawable, canvas: Canvas, paint: Paint, size: Int) {
        paint.color = colors[0]
        val frame = shapePath(size * 0.94f, variant)
        canvas.save()
        canvas.translate(size * 0.03f, size * 0.03f)
        canvas.drawPath(frame, paint)
        canvas.restore()
        drawClipped(source, canvas, size, 0.74f) { path ->
            path.addRoundRect(RectF(size * 0.05f, size * 0.05f, size * 0.95f, size * 0.95f), size * (0.13f + variant * 0.06f), size * (0.13f + variant * 0.06f), Path.Direction.CW)
        }
    }

    private fun drawSource(source: Drawable, canvas: Canvas, size: Int, insetFraction: Float, paint: Paint? = null) {
        val inset = size * insetFraction
        val oldFilter = source.colorFilter
        if (paint?.colorFilter != null) source.colorFilter = paint.colorFilter
        source.setBounds(inset.toInt(), inset.toInt(), (size - inset).toInt(), (size - inset).toInt())
        source.draw(canvas)
        source.colorFilter = oldFilter
    }

    private fun drawClipped(source: Drawable, canvas: Canvas, size: Int, iconScale: Float, addMask: (Path) -> Unit) {
        val mask = Path().also(addMask)
        val inset = size * (1f - iconScale) / 2f
        canvas.save()
        canvas.clipPath(mask)
        source.setBounds(inset.toInt(), inset.toInt(), (size - inset).toInt(), (size - inset).toInt())
        source.draw(canvas)
        canvas.restore()
    }

    private fun shapePath(size: Float, shape: Int): Path {
        val path = Path()
        val half = size / 2f
        when (shape) {
            0 -> path.addCircle(half, half, half * 0.94f, Path.Direction.CW)
            1 -> path.addRoundRect(RectF(size * 0.08f, size * 0.08f, size * 0.92f, size * 0.92f), size * 0.22f, size * 0.22f, Path.Direction.CW)
            2 -> path.moveTo(half, size * 0.04f).also { path.lineTo(size * 0.96f, half); path.lineTo(half, size * 0.96f); path.lineTo(size * 0.04f, half); path.close() }
            3 -> path.moveTo(size * 0.25f, size * 0.04f).also { path.lineTo(size * 0.75f, size * 0.04f); path.lineTo(size * 0.96f, half); path.lineTo(size * 0.75f, size * 0.96f); path.lineTo(size * 0.25f, size * 0.96f); path.lineTo(size * 0.04f, half); path.close() }
            else -> path.addRoundRect(RectF(size * 0.04f, size * 0.04f, size * 0.96f, size * 0.96f), size * 0.38f, size * 0.38f, Path.Direction.CW)
        }
        return path
    }

    private fun RectF.insetCopy(amount: Float) = RectF(left + amount, top + amount, right - amount, bottom - amount)

    companion object {
        private val palettes = arrayOf(
            intArrayOf(0xFF263238.toInt(), 0xFFF5F5F5.toInt()),
            intArrayOf(0xFF102A43.toInt(), 0xFF62B6CB.toInt()),
            intArrayOf(0xFF4A1942.toInt(), 0xFFFFB4A2.toInt()),
            intArrayOf(0xFF16302B.toInt(), 0xFFB7E4C7.toInt()),
            intArrayOf(0xFFFFE8D6.toInt(), 0xFF7F5539.toInt()),
        )
    }
}
