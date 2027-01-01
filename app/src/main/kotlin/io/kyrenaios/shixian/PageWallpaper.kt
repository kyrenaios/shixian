package io.kyrenaios.shixian

import android.app.WallpaperColors
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import kotlin.math.max

/** Plain paper by day, inked stone by night. The home screen draws its own page; this is for the lock screen. */
class PageWallpaper : WallpaperService() {
    private val engines = mutableSetOf<PageEngine>()
    private var night = false

    override fun onCreate() { super.onCreate(); night = isNight(resources.configuration) }
    override fun onCreateEngine(): Engine = PageEngine()

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        if (isNight(config) == night) return
        night = !night
        engines.forEach { it.themeChanged() }
    }

    private fun isNight(c: Configuration) = c.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private inner class PageEngine : Engine() {
        override fun onCreate(holder: SurfaceHolder) { super.onCreate(holder); setOffsetNotificationsEnabled(false); engines += this }
        override fun onDestroy() { engines -= this; super.onDestroy() }
        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = paint()
        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) = paint()
        fun themeChanged() { paint(); notifyColorsChanged() }

        /** Tells the system whether text and bar icons over it should be dark or light. */
        override fun onComputeColors(): WallpaperColors =
            if (night) WallpaperColors(Color.valueOf(0xFF191817.toInt()), Color.valueOf(0xFF928A7A.toInt()), null, WallpaperColors.HINT_SUPPORTS_DARK_THEME)
            else WallpaperColors(Color.valueOf(0xFFE8DABC.toInt()), Color.valueOf(0xFFBA2B1A.toInt()), null, WallpaperColors.HINT_SUPPORTS_DARK_TEXT)

        private fun paint() {
            val holder = surfaceHolder
            if (!holder.surface.isValid) return
            val c = holder.lockHardwareCanvas() ?: return
            try {
                val page = app.art.asset(if (night) R.drawable.stone else R.drawable.paper)
                val w = c.width.toFloat(); val h = c.height.toFloat()
                // Fill the width, so the binding stays at the screen's edge; stretch only to cover a taller screen.
                val tall = max(h, page.height * w / page.width)
                c.drawBitmap(page, null, RectF(0f, (h - tall) / 2, w, (h + tall) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            } finally {
                holder.unlockCanvasAndPost(c)
            }
        }
    }
}
