package com.digitalcraft.aiwallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Creates 210 distinct original procedural wallpapers for offline browsing. */
fun createBundledWallpaperLibrary(context: Context): List<WallpaperItem> {
    val categories = listOf(
        "Anime", "Cartoon", "Nature", "Wildlife", "Birds", "Ocean", "Mountains",
        "Flowers", "Galaxy", "Sci-Fi", "Cyberpunk", "Cars", "Bikes", "Luxury",
        "Architecture", "Travel", "Fantasy", "Mythology", "Horror", "Gaming",
        "Superheroes", "Movies", "Music", "Sports", "Fitness", "Love", "Aesthetic",
        "Minimalist", "AMOLED", "Abstract", "3D Art", "Digital Art", "Quotes",
        "Devotional", "Festivals", "Seasons", "Food", "Fashion", "Photography", "Technology",
        "Galaxy", "Nature"
    )
    val root = File(context.filesDir, "offline_wallpapers").apply { mkdirs() }
    val palettes = listOf(
        intArrayOf(0xFF090B20.toInt(), 0xFF4B1D78.toInt(), 0xFF16B6C8.toInt()),
        intArrayOf(0xFF071B2B.toInt(), 0xFF126E75.toInt(), 0xFFB5D9A5.toInt()),
        intArrayOf(0xFF260D24.toInt(), 0xFF9A2855.toInt(), 0xFFFFB36B.toInt()),
        intArrayOf(0xFF101321.toInt(), 0xFF303D70.toInt(), 0xFF9D8BFF.toInt()),
        intArrayOf(0xFF080808.toInt(), 0xFF343434.toInt(), 0xFFB5B5B5.toInt()),
        intArrayOf(0xFF14202E.toInt(), 0xFF315C88.toInt(), 0xFF70D6C6.toInt()),
        intArrayOf(0xFF28132F.toInt(), 0xFF704080.toInt(), 0xFFFF8FB1.toInt())
    )
    val output = ArrayList<WallpaperItem>(210)
    categories.forEachIndexed { categoryIndex, category ->
        repeat(5) { variant ->
            val index = categoryIndex * 5 + variant
            val file = File(root, "dv_wallpaper_%03d.jpg".format(index + 1))
            if (!file.exists() || file.length() < 8000L) {
                val random = Random(7319 + index * 7919)
                val palette = palettes[(categoryIndex + variant) % palettes.size]
                val bitmap = Bitmap.createBitmap(360, 640, Bitmap.Config.RGB_565)
                val canvas = Canvas(bitmap)
                val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, 0f, 360f, 640f, palette[0], palette[1], Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, 360f, 640f, background)
                background.shader = null
                val glow = Paint(Paint.ANTI_ALIAS_FLAG)
                repeat(4) { n ->
                    val x = random.nextInt(-50, 410).toFloat()
                    val y = random.nextInt(-30, 680).toFloat()
                    val radius = random.nextInt(75, 190).toFloat()
                    glow.shader = RadialGradient(x, y, radius, palette[(n + 1) % 3], 0x00101010, Shader.TileMode.CLAMP)
                    canvas.drawCircle(x, y, radius, glow)
                }
                glow.shader = null
                val shape = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = random.nextInt(2, 8).toFloat()
                    color = palette[2]
                    alpha = 145
                }
                repeat(12) { n ->
                    val cx = random.nextInt(-20, 380).toFloat()
                    val cy = random.nextInt(-20, 660).toFloat()
                    val radius = random.nextInt(18, 125).toFloat()
                    shape.alpha = random.nextInt(35, 170)
                    when ((index + n) % 3) {
                        0 -> canvas.drawCircle(cx, cy, radius, shape)
                        1 -> canvas.drawRoundRect(cx - radius, cy - radius, cx + radius, cy + radius, 18f, 18f, shape)
                        else -> {
                            val path = Path()
                            for (p in 0..5) {
                                val a = (p * 60.0 - 90.0) * Math.PI / 180.0
                                val px = cx + cos(a).toFloat() * radius
                                val py = cy + sin(a).toFloat() * radius
                                if (p == 0) path.moveTo(px, py) else path.lineTo(px, py)
                            }
                            path.close()
                            canvas.drawPath(path, shape)
                        }
                    }
                }
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette[2]
                    alpha = 70
                    strokeWidth = 1.4f
                }
                repeat(22) {
                    val x = random.nextInt(0, 360).toFloat()
                    val y = random.nextInt(0, 640).toFloat()
                    canvas.drawLine(x, y, x + random.nextInt(-90, 90), y + random.nextInt(25, 180), line)
                }
                val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, 0f, 0f, 640f, 0x66000000, 0x00000000, Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, 360f, 640f, vignette)
                FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                bitmap.recycle()
            }
            output += WallpaperItem(
                id = "offline-${index + 1}",
                category = category,
                title = "${category} • ${variant + 1}",
                imageUrl = file.toURI().toString(),
                createdAt = "2026-12-%02dT00:00:00Z".format((index % 20) + 1),
                isAiGenerated = true
            )
        }
    }
    return output.distinctBy { it.id }
}
