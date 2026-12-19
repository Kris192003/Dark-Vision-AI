package com.digitalcraft.aiwallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import kotlin.math.sin
import kotlin.random.Random

class LiveNebulaWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = NebulaEngine()

    private inner class NebulaEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var visible = false
        private var frame = 0f
        private val stars = List(90) {
            Triple(Random(it * 31 + 7).nextFloat(), Random(it * 71 + 3).nextFloat(), 0.5f + Random(it * 17 + 2).nextFloat() * 2f)
        }
        private val drawRunner = object : Runnable {
            override fun run() {
                drawFrame()
                if (visible) handler.postDelayed(this, 40L)
            }
        }

        override fun onVisibilityChanged(visibleNow: Boolean) {
            visible = visibleNow
            handler.removeCallbacks(drawRunner)
            if (visible) handler.post(drawRunner)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            handler.removeCallbacks(drawRunner)
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            visible = false
            handler.removeCallbacks(drawRunner)
            super.onDestroy()
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    val w = canvas.width.toFloat()
                    val h = canvas.height.toFloat()
                    paint.shader = LinearGradientCompat(w, h)
                    canvas.drawRect(0f, 0f, w, h, paint)
                    paint.shader = null

                    val drift = (sin(frame * 0.012f) + 1f) / 2f
                    glow(canvas, w * (0.22f + drift * 0.12f), h * 0.30f, w * 0.68f, intArrayOf(0x663E2B91, 0x223D2B91, Color.TRANSPARENT))
                    glow(canvas, w * (0.78f - drift * 0.10f), h * 0.68f, w * 0.72f, intArrayOf(0x554A1F78, 0x223B2B78, Color.TRANSPARENT))
                    glow(canvas, w * 0.52f, h * (0.46f + drift * 0.04f), w * 0.48f, intArrayOf(0x334C67B8, 0x113A58A0, Color.TRANSPARENT))

                    stars.forEachIndexed { index, star ->
                        val x = (star.first * w + sin(frame * 0.006f + index) * 8f + w) % w
                        val y = (star.second * h + frame * (0.10f + (index % 4) * 0.025f)) % h
                        val twinkle = 0.45f + (sin(frame * 0.04f + index) + 1f) * 0.25f
                        paint.color = Color.argb((twinkle * 255).toInt(), 225, 225, 255)
                        paint.alpha = (twinkle * 255).toInt()
                        canvas.drawCircle(x, y, star.third, paint)
                    }
                    paint.alpha = 255
                    frame += 1f
                }
            } catch (_: Exception) {
            } finally {
                if (canvas != null) holder.unlockCanvasAndPost(canvas)
            }
        }

        private fun glow(canvas: Canvas, x: Float, y: Float, radius: Float, colors: IntArray) {
            paint.shader = RadialGradient(x, y, radius, colors, floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, radius, paint)
            paint.shader = null
        }

        private fun LinearGradientCompat(w: Float, h: Float): Shader =
            android.graphics.LinearGradient(0f, 0f, w, h, intArrayOf(0xFF050611.toInt(), 0xFF11102A.toInt(), 0xFF050611.toInt()), null, Shader.TileMode.CLAMP)
    }
}
