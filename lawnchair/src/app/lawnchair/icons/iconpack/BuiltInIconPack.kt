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
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import app.lawnchair.icons.ExtendedBitmapDrawable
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
        // LauncherActivityInfo.getIcon() can return an OEM-tinted themed icon. Load the
        // activity's declared drawable directly so transparent styles keep the app's artwork
        // and original colors; fall back when the package doesn't expose a drawable resource.
        val icon = loadOriginalIcon(activity, iconDpi)
        val size = (iconDpi.takeIf { it > 0 } ?: context.resources.displayMetrics.densityDpi)
            .coerceAtLeast(72)
        val rendered = style.render(icon, size)
        val maxVisualScale = if (style.index == 6) maxSafeScaleForTransparentContent(rendered) else 1f
        return ExtendedBitmapDrawable.wrap(
            context.resources,
            BitmapDrawable(context.resources, rendered),
            true,
            maxVisualScale,
        )!!
    }

    private fun maxSafeScaleForTransparentContent(bitmap: Bitmap): Float {
        var minX = bitmap.width
        var minY = bitmap.height
        var maxX = -1
        var maxY = -1
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                if ((bitmap.getPixel(x, y) ushr 24) >= 128) {
                    minX = minOf(minX, x)
                    minY = minOf(minY, y)
                    maxX = maxOf(maxX, x)
                    maxY = maxOf(maxY, y)
                }
            }
        }
        if (maxX < minX || maxY < minY) return 1f
        val contentFraction = maxOf(maxX - minX + 1, maxY - minY + 1) /
            maxOf(bitmap.width, bitmap.height).toFloat()
        if (contentFraction >= 0.99f) return 1f
        // Leave a small transparent safety margin so the subsequent Launcher normalization
        // can enlarge the icon without clipping its visible artwork.
        return (0.97f / contentFraction).coerceAtLeast(1f)
    }

    private fun loadOriginalIcon(
        activity: android.content.pm.LauncherActivityInfo,
        iconDpi: Int,
    ): Drawable {
        val activityInfo = activity.activityInfo
        val iconRes = activityInfo.icon.takeIf { it != 0 }
            ?: activityInfo.applicationInfo.icon
        if (iconRes != 0) {
            try {
                val resources = context.packageManager.getResourcesForApplication(
                    activityInfo.applicationInfo,
                )
                resources.getDrawableForDensity(iconRes, iconDpi, null)?.let { return it }
            } catch (_: Exception) {
                // Some apps expose an icon ID that is only valid for PackageManager lookup.
            }
        }
        // Avoid LauncherActivityInfo.getIcon() here: some OEM launchers return their own
        // themed (or plain default) icon instead of the app's declared one. That result gets
        // cached, which makes apps look like they never had an icon.
        return try {
            context.packageManager.getApplicationIcon(activityInfo.applicationInfo)
        } catch (_: Exception) {
            activity.getIcon(iconDpi)
        }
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
        /** Raw app foreground artwork on a transparent canvas, with no added icon tile. */
        const val DEFAULT_TRANSPARENT_PACKAGE = "app.lawnchair.builtin.p07"

        fun forPackage(context: Context, packageName: String): BuiltInIconPack? {
            val index = when (packageName) {
                MONO_PACKAGE -> 0
                SOFT_PACKAGE -> 30
                CIRCLE_PACKAGE -> 40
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
        if (family < 6) {
            drawTransparent(source, canvas, paint, size)
            return bitmap
        }
        val pad = size * 0.055f
        val frame = RectF(pad, pad, size - pad, size - pad)
        val radius = size * (0.19f + variant * 0.025f)

        when (family) {
            6 -> drawGradient(source, canvas, paint, size, frame, radius)
            7 -> drawGlass(source, canvas, paint, size, frame, radius)
            8 -> drawGeometric(source, canvas, paint, size)
            else -> drawShape(source, canvas, paint, size)
        }
        return bitmap
    }

    private fun drawTransparent(source: Drawable, canvas: Canvas, paint: Paint, size: Int) {
        val artwork = (source as? AdaptiveIconDrawable)?.foreground ?: source
        val baseInset = 0.07f + variant * 0.018f
        val alphaBounds = if (index == 6) findTransparentContentBounds(artwork) else null
        val inset = size * baseInset
        val tint = android.graphics.PorterDuffColorFilter(colors[1], android.graphics.PorterDuff.Mode.SRC_IN)
        when (family) {
            0 -> drawArtwork(artwork, canvas, size, inset, tint)
            1 -> if (alphaBounds != null) {
                drawArtworkWithContentSize(artwork, canvas, size, alphaBounds, 48, baseInset)
            } else {
                drawArtwork(artwork, canvas, size, inset, null)
            }
            2 -> drawArtwork(artwork, canvas, size, inset, tint)
            3 -> {
                val low = (10 + variant * 2).coerceAtMost(size)
                val small = Bitmap.createBitmap(low, low, Bitmap.Config.ARGB_8888)
                val miniCanvas = Canvas(small)
                artwork.setBounds(0, 0, low, low)
                artwork.draw(miniCanvas)
                paint.isFilterBitmap = false
                canvas.drawBitmap(small, null, RectF(inset, inset, size - inset, size - inset), paint)
                paint.isFilterBitmap = true
                small.recycle()
            }
            4 -> {
                val offset = size * (0.025f + variant * 0.005f)
                drawArtwork(artwork, canvas, size, inset, tint, offset, 0f, 100)
                drawArtwork(artwork, canvas, size, inset, tint, -offset, 0f, 100)
                drawArtwork(artwork, canvas, size, inset, null)
            }
            else -> {
                paint.color = colors[1]
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = size * (0.018f + variant * 0.004f)
                canvas.drawCircle(size / 2f, size / 2f, size * (0.43f - variant * 0.015f), paint)
                if (variant % 2 == 0) {
                    canvas.drawCircle(size / 2f, size / 2f, size * 0.35f, paint)
                } else {
                    canvas.drawArc(size * 0.12f, size * 0.12f, size * 0.88f, size * 0.88f, 205f, 125f, false, paint)
                }
                paint.style = Paint.Style.FILL
                drawArtwork(artwork, canvas, size, inset + size * 0.04f, null)
            }
        }
    }

    private fun findTransparentContentBounds(artwork: Drawable): Rect? {
        val probeSize = 48
        val probe = Bitmap.createBitmap(probeSize, probeSize, Bitmap.Config.ARGB_8888)
        val originalBounds = Rect(artwork.bounds)
        val originalColorFilter = artwork.colorFilter
        val originalAlpha = artwork.alpha
        try {
            artwork.colorFilter = null
            artwork.alpha = 255
            artwork.setBounds(0, 0, probeSize, probeSize)
            artwork.draw(Canvas(probe))

            var minX = probeSize
            var minY = probeSize
            var maxX = -1
            var maxY = -1
            for (y in 0 until probeSize) {
                for (x in 0 until probeSize) {
                    // Ignore soft drop shadows and edge glow; they can span the whole
                    // canvas and hide the actual transparent padding around the artwork.
                    if ((probe.getPixel(x, y) ushr 24) >= 128) {
                        minX = minOf(minX, x)
                        minY = minOf(minY, y)
                        maxX = maxOf(maxX, x)
                        maxY = maxOf(maxY, y)
                    }
                }
            }
            if (maxX < minX || maxY < minY) return null
            val contentFraction = maxOf(maxX - minX + 1, maxY - minY + 1) / probeSize.toFloat()
            return Rect(minX, minY, maxX + 1, maxY + 1).takeIf { contentFraction < 0.99f }
        } finally {
            artwork.setBounds(originalBounds)
            artwork.colorFilter = originalColorFilter
            artwork.alpha = originalAlpha
            probe.recycle()
        }
    }

    private fun drawArtworkWithContentSize(
        artwork: Drawable,
        canvas: Canvas,
        size: Int,
        contentBounds: Rect,
        probeSize: Int,
        baseInset: Float,
    ) {
        val sourceFraction = maxOf(contentBounds.width(), contentBounds.height()) / probeSize.toFloat()
        val currentFraction = sourceFraction * (1f - 2f * baseInset)
        // Transparent foregrounds often include generous alpha padding in the app artwork.
        // Target the visible content itself so these icons remain legible in the app drawer.
        val targetFraction = maxOf(sourceFraction, currentFraction, 0.88f)
        val scale = targetFraction / sourceFraction
        val centerX = contentBounds.exactCenterX() / probeSize
        val centerY = contentBounds.exactCenterY() / probeSize
        val extent = (size * scale).toInt()
        val left = (size * (0.5f - centerX * scale)).toInt()
        val top = (size * (0.5f - centerY * scale)).toInt()
        val originalBounds = Rect(artwork.bounds)
        artwork.setBounds(left, top, left + extent, top + extent)
        artwork.draw(canvas)
        artwork.setBounds(originalBounds)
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

    private fun drawArtwork(
        artwork: Drawable,
        canvas: Canvas,
        size: Int,
        inset: Float,
        colorFilter: android.graphics.ColorFilter?,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        alpha: Int = 255,
    ) {
        val oldFilter = artwork.colorFilter
        val oldAlpha = artwork.alpha
        artwork.colorFilter = colorFilter
        artwork.alpha = alpha
        artwork.setBounds(
            (inset + offsetX).toInt(),
            (inset + offsetY).toInt(),
            (size - inset + offsetX).toInt(),
            (size - inset + offsetY).toInt(),
        )
        artwork.draw(canvas)
        artwork.colorFilter = oldFilter
        artwork.alpha = oldAlpha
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
