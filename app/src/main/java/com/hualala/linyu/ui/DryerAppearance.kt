package com.hualala.linyu.ui

import android.app.Activity
import android.app.Application
import android.graphics.*
import android.graphics.drawable.*
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import com.hualala.linyu.R
import com.hualala.linyu.ui.theme.Wishdrift
import java.util.WeakHashMap
import java.util.concurrent.Executors

/** The device picker and order screens belong to the installed Android host.
 * Restyle their existing views only. No changes to adapters, intents, input or payment callbacks.
 */
internal object DryerAppearance : Application.ActivityLifecycleCallbacks {
    private var attached = false
    var dark = false
    private var lastDark: Boolean? = null
    private val palette get() = if (dark) Wishdrift.Dark else Wishdrift.Light
    private val visited = WeakHashMap<View, Int>()
    private val listeners = WeakHashMap<Activity, ViewTreeObserver.OnGlobalLayoutListener>()
    private val pendingFrames = WeakHashMap<Activity, Runnable>()
    private val main = Handler(Looper.getMainLooper())
    private val decoder = Executors.newSingleThreadExecutor { r -> Thread(r, "solu-dryer-art").apply { isDaemon = true } }
    @Volatile private var wind: Bitmap? = null
    @Volatile private var decodingArt = false

    fun register(app: Application) {
        if (attached) return
        attached = true
        app.registerActivityLifecycleCallbacks(this)
    }

    private fun loadArtAsync(activity: Activity, target: WindBackdrop) {
        wind?.let {
            target.updateArt(it)
            return
        }
        if (decodingArt) return
        decodingArt = true
        val res = activity.applicationContext.resources
        decoder.execute {
            val bmp = runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                val atlas = BitmapFactory.decodeResource(res, R.drawable.zz_wishdrift_campus, opts) ?: return@runCatching null
                val half = atlas.width / 2
                val cropped = Bitmap.createBitmap(atlas, half + 3, 3, (half - 6).coerceAtLeast(1), (atlas.height / 2 - 6).coerceAtLeast(1))
                if (cropped !== atlas) atlas.recycle()
                cropped
            }.getOrNull()
            decodingArt = false
            if (bmp != null) {
                wind = bmp
                main.post { target.updateArt(bmp) }
            }
        }
    }

    private fun Activity.named(key: String): View? {
        val id = resources.getIdentifier(key, "id", packageName)
        return if (id == 0) null else findViewById<View>(id)
    }

    override fun onActivityResumed(a: Activity) {
        if (!a.javaClass.name.startsWith("com.nebula.ui.activity.")) return
        val page = a.javaClass.simpleName
        if (page !in setOf(
                "NearbyDevicesListActivity", "LoginActivity", "Main2Activity", "BlowerModeActivity",
                "DeviceListActivity", "ChoseModeActivity", "ZxingActivity",
                "MOrderDetailsActivity", "InputNumActivity", "UserSettingActivity", "AccountActivity", "AccountDetailActivity"
            )
        ) return
        val content = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        val colors = palette
        if (lastDark != dark) {
            visited.clear()
            lastDark = dark
        }
        val controller = WindowCompat.getInsetsController(a.window, a.window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
        content.setBackgroundColor(colors.skyTop.toArgb())
        val nearby = page == "NearbyDevicesListActivity"
        if (page == "ZxingActivity") {
            content.setBackgroundColor(Color.BLACK)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            listOf("zxing_back", "input_device_code", "zxing_flash").forEach { key ->
                val v = a.named(key) as? ImageView ?: return@forEach
                v.imageTintList = android.content.res.ColorStateList.valueOf(Wishdrift.Action.toArgb())
            }
            return
        }
        if (nearby || page == "LoginActivity") {
            val title = a.named(if (nearby) "activity_list_title" else "view_bg")
            val tail = a.named(if (nearby) "list" else "btn_login_regist")
            val root = title?.parent as? ViewGroup
            val existing = root?.background as? WindBackdrop
            if (root != null && tail != null && (existing == null || existing.isDark != dark)) {
                val backdrop = WindBackdrop(title, tail, nearby, wind, colors, dark)
                root.background = backdrop
                if (nearby) title.setBackgroundColor(Color.TRANSPARENT)
                loadArtAsync(a, backdrop)
            }
        }
        val deviceIcon = if (page == "DeviceListActivity") a.resources.getIdentifier("icon", "id", a.packageName) else 0
        fun applyTheme() {
            if (!a.isDestroyed && !a.isFinishing) recolor(content, colors, nearby, deviceIcon)
        }
        applyTheme()
        if (!listeners.containsKey(a)) {
            val frameTask = Runnable {
                pendingFrames.remove(a)
                applyTheme()
            }
            val observer = ViewTreeObserver.OnGlobalLayoutListener {
                if (!a.isDestroyed && !a.isFinishing && !pendingFrames.containsKey(a)) {
                    pendingFrames[a] = frameTask
                    content.postOnAnimation(frameTask)
                }
            }
            listeners[a] = observer
            content.viewTreeObserver.addOnGlobalLayoutListener(observer)
        }
    }

    private fun recolor(v: View, p: Wishdrift.Palette, picker: Boolean = false, deviceIcon: Int = 0) {
        // Build-time resource mapping already points device icons to zz_solu_wind; only clear stray tint/filter without re-inflating drawables.
        if (deviceIcon != 0 && v.id == deviceIcon && v is ImageView) {
            if (v.imageTintList != null) v.imageTintList = null
            if (v.colorFilter != null) v.clearColorFilter()
        }
        val bg = v.background
        if (visited[v] != System.identityHashCode(bg)) {
            val color = when (bg) {
                is ColorDrawable -> bg.color
                is GradientDrawable -> bg.color?.defaultColor ?: bg.colors?.firstOrNull()
                else -> null
            }
            val newColor = when (color?.and(0xffffff)) {
                0xf3f6fe, 0xdde5fb, 0xe4ecfd, 0xffefe0, 0xfff5ea, 0xffe9d3, 0xffe9d4, 0xffe8d0, 0xffdec0, 0xffd8b2 -> p.skyMid.toArgb()
                0xffffff, 0xfffaf4, 0xfff8f0, 0xfff6ec, 0xfff7ef, 0xfff9f2 -> p.surface.toArgb()
                0xffa748, 0xe75604, 0xc54a0a, 0xf88b33 -> Wishdrift.Action.toArgb()
                else -> null
            }
            if (newColor != null && color != newColor) {
                when (bg) {
                    is ColorDrawable -> v.setBackgroundColor(newColor)
                    is GradientDrawable -> {
                        val shape = bg.mutate() as GradientDrawable
                        if (shape.colors != null && newColor == Wishdrift.Action.toArgb())
                            shape.colors = Wishdrift.HeroStops.map { it.toArgb() }.toIntArray()
                        else shape.setColor(newColor)
                        shape.setStroke(0, Color.TRANSPARENT)
                    }
                }
            }
            visited[v] = System.identityHashCode(v.background)
        }
        if (picker && v is ImageView && v.drawable != null && v.width <= 56 * v.resources.displayMetrics.density
            && v.imageTintList?.defaultColor != p.link.toArgb()
        ) v.imageTintList = android.content.res.ColorStateList.valueOf(p.link.toArgb())
        if (v is TextView) {
            val replacement = when (v.currentTextColor and 0xffffff) {
                0x0d1017, 0x2a2f3a, 0x37170e, 0x37180f, 0x3d271e, 0x402219 -> p.ink.toArgb()
                0x5f6675, 0x705041, 0x795849 -> p.secondary.toArgb()
                0x0b5be4, 0xc54a0a, 0xe75604, 0xff7914 -> p.link.toArgb()
                else -> if (picker && dark && Color.luminance(v.currentTextColor) < .33f && Color.alpha(v.currentTextColor) > 200)
                    p.link.toArgb() else null
            }
            if (replacement != null && replacement != v.currentTextColor && !v.textColors.isStateful) v.setTextColor(replacement)
            if (v is EditText) {
                val hint = v.currentHintTextColor
                val targetHint = p.secondary.toArgb()
                if ((hint == 0xff705041.toInt() || hint == 0xff5f6675.toInt()) && hint != targetHint) {
                    v.setHintTextColor(targetHint)
                }
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) recolor(v.getChildAt(i), p, picker, deviceIcon)
    }

    override fun onActivityPaused(a: Activity) {
        val content = a.findViewById<View>(android.R.id.content)
        pendingFrames.remove(a)?.let { content?.removeCallbacks(it) }
        val observer = listeners.remove(a) ?: return
        val tree = content?.viewTreeObserver
        if (tree?.isAlive == true) tree.removeOnGlobalLayoutListener(observer)
    }

    override fun onActivityCreated(a: Activity, b: Bundle?) {}
    override fun onActivityStarted(a: Activity) {}
    override fun onActivityStopped(a: Activity) {}
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
    override fun onActivityDestroyed(a: Activity) { onActivityPaused(a) }

    private class WindBackdrop(
        val head: View,
        val tail: View,
        val nearby: Boolean,
        @Volatile var art: Bitmap?,
        val p: Wishdrift.Palette,
        val isDark: Boolean
    ) : Drawable() {
        private val dp = head.resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val path = Path()
        private val panel = RectF()
        private val source = Rect()
        private val sky = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(p.skyTop.toArgb(), p.skyMid.toArgb(), p.skyLow.toArgb())
        )

        fun updateArt(bmp: Bitmap) {
            art = bmp
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            sky.bounds = bounds
            sky.draw(canvas)
            val top = if (nearby) head.bottom + 7 * dp else 10 * dp
            val end = if (nearby) tail.top - 10 * dp else head.bottom - 6 * dp
            panel.set(16 * dp, top, bounds.width() - 16 * dp, end)
            val image = art ?: return
            if (panel.height() < 32 * dp || panel.width() <= 0f) return
            val scale = maxOf(panel.width() / image.width, panel.height() / image.height)
            val w = (panel.width() / scale).toInt()
            val h = (panel.height() / scale).toInt()
            source.set((image.width - w) / 2, (image.height - h) / 2, (image.width + w) / 2, (image.height + h) / 2)
            path.rewind()
            path.addRoundRect(panel, 24 * dp, 24 * dp, Path.Direction.CW)
            val n = canvas.save()
            canvas.clipPath(path)
            canvas.drawBitmap(image, source, panel, paint)
            canvas.restoreToCount(n)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.OPAQUE
    }
}
