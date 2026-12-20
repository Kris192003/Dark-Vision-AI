package com.digitalcraft.aiwallpaper

import android.app.WallpaperManager
import android.app.WallpaperInfo
import android.content.ComponentName
import android.content.Intent
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import android.content.ContentValues
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

private const val API_BASE = "https://dark-vision-ai-backend.onrender.com"
private val Ink = Color(0xFF080A12)
private val Panel = Color(0xFF171A28)
private val Violet = Color(0xFF9B7BFF)
private val Muted = Color(0xFF9AA3B8)
private val categories = listOf("All", "Trending", "AI Generated", "Anime", "Cartoon", "Nature", "Wildlife", "Birds", "Ocean", "Mountains", "Flowers", "Galaxy", "Sci-Fi", "Cyberpunk", "Cars", "Bikes", "Luxury", "Architecture", "Travel", "Fantasy", "Mythology", "Horror", "Gaming", "Superheroes", "Movies", "Music", "Sports", "Fitness", "Love", "Aesthetic", "Minimalist", "AMOLED", "Abstract", "3D Art", "Digital Art", "Quotes", "Devotional", "Festivals", "Seasons", "Food", "Fashion", "Photography", "Technology")

data class WallpaperItem(
    val id: String,
    val category: String,
    val title: String,
    val imageUrl: String,
    val createdAt: String,
    val isAiGenerated: Boolean = false
)

class MainActivity : ComponentActivity() {
    private fun scheduleLauncherIconRotation() {
        val request = PeriodicWorkRequestBuilder<IconRotationWorker>(1, TimeUnit.HOURS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "dark_vision_launcher_icon_rotation",
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scheduleLauncherIconRotation()
        setContent { DarkVisionApp() }
    }
}

@Composable
private fun DarkVisionApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedTab by remember { mutableStateOf("Explore") }
    val bundledWallpapers = remember {
        listOf(
            WallpaperItem(
                id = "local-galaxy-nebula",
                category = "Galaxy",
                title = "Violet Nebula",
                imageUrl = "file:///android_asset/wallpapers/galaxy_nebula.webp",
                createdAt = "2026-12-19T20:00:00Z",
                isAiGenerated = true
            )
        )
    }
    var wallpapers by remember { mutableStateOf(bundledWallpapers) }
    // Do not display generated geometric placeholders as finished wallpapers.
    // Keep only verified artwork until real category assets are integrated.
    var savedIds by remember { mutableStateOf(loadSavedIds(context)) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showIntro by remember { mutableStateOf(true) }
    var previewWallpaper by remember { mutableStateOf<WallpaperItem?>(null) }
    val introScale = remember { Animatable(0.72f) }
    val introAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        introAlpha.animateTo(1f, tween(450))
        introScale.animateTo(1f, tween(850, easing = FastOutSlowInEasing))
        kotlinx.coroutines.delay(1150)
        introAlpha.animateTo(0f, tween(350))
        showIntro = false
    }

    suspend fun refresh() {
        loading = true
        error = null
        try {
            val remoteWallpapers = withContext(Dispatchers.IO) {
                val endpoint = "$API_BASE/wallpapers?limit=300"
                val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 18000
                }
                try {
                    if (connection.responseCode !in 200..299) throw java.io.IOException("Server returned ${connection.responseCode}")
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val array = JSONArray(body)
                    buildList {
                        for (i in 0 until array.length()) {
                            val item = array.getJSONObject(i)
                            val path = item.optString("url")
                            if (path.isNotBlank()) add(
                                WallpaperItem(
                                    id = item.optString("id"),
                                    category = item.optString("category", "Wallpaper"),
                                    title = item.optString("trend_title", item.optString("category")),
                                    imageUrl = if (path.startsWith("http")) path else API_BASE + path,
                                    createdAt = item.optString("created_at"),
                                    isAiGenerated = item.optBoolean("is_ai_generated", item.optString("model").contains("gemini", true))
                                )
                            )
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            }
            wallpapers = (wallpapers + remoteWallpapers).distinctBy { it.id }
        } catch (e: Exception) {
            // Keep bundled wallpapers available even when the free backend is asleep/offline.
            if (wallpapers.isEmpty()) wallpapers = bundledWallpapers
            error = if (wallpapers.isEmpty()) (e.message ?: "Could not load wallpapers. Check your connection and try again.") else null
        } finally {
            loading = false
        }
    }

    LaunchedEffect(selectedCategory) { refresh() }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Violet, background = Ink, surface = Panel,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Ink,
            topBar = {
                Row(
                    Modifier.fillMaxWidth().background(Ink).padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("DARK VISION AI", color = Violet, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                        Text(if (selectedTab == "Explore") "Wallpaper universe" else "Your collection", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    TextButton(onClick = {
                        context.startActivity(Intent(context, VideoGenerationActivity::class.java))
                    }) { Text("AI Video", color = Violet) }
                    TextButton(onClick = {
                        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(context, LiveNebulaWallpaperService::class.java))
                        }
                        context.startActivity(intent)
                    }) { Text("Live", color = Violet) }
                    IconButton(onClick = { scope.launch { refresh() } }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh wallpapers", tint = Color.White)
                    }
                }
            },
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    NavigationBarItem(
                        selected = selectedTab == "Explore",
                        onClick = { selectedTab = "Explore" },
                        icon = { Icon(Icons.Default.Wallpaper, contentDescription = null) },
                        label = { Text("Explore") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == "Saved",
                        onClick = { selectedTab = "Saved"; selectedCategory = "All" },
                        icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                        label = { Text("Saved") }
                    )
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (selectedTab == "Explore") {
                    Text("Fresh AI wallpapers from your live library", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
                    Spacer(Modifier.height(12.dp))
                    androidx.compose.foundation.lazy.LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(categories) { category ->
                            FilterChip(
                                selected = selectedCategory == category,
                                onClick = { selectedCategory = category },
                                label = { Text(category) }
                            )
                        }
                    }
                } else {
                    Text("Wallpapers you saved on this device", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                }

                val categoryWallpapers = when (selectedCategory) {
                    "All" -> wallpapers
                    "AI Generated" -> wallpapers.filter { it.isAiGenerated }
                    // Until the backend supplies popularity metrics, Trending shows the newest additions.
                    "Trending" -> wallpapers.sortedByDescending { it.createdAt }
                    else -> wallpapers.filter { it.category.equals(selectedCategory, true) }
                }
                val visible = if (selectedTab == "Saved") wallpapers.filter { it.id in savedIds } else categoryWallpapers
                when {
                    loading && wallpapers.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Violet)
                    }
                    error != null && wallpapers.isEmpty() -> Column(
                        Modifier.fillMaxSize().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("Could not connect", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(error ?: "", color = Muted)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { scope.launch { refresh() } }) { Text("Try again") }
                    }
                    visible.isEmpty() -> Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (selectedTab == "Saved") "No saved wallpapers yet" else "No wallpapers yet", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text(if (selectedTab == "Saved") "Tap the heart on any wallpaper to save it." else "Your gallery will fill when the backend generates and stores images.", color = Muted)
                            if (selectedTab == "Explore") {
                                Spacer(Modifier.height(14.dp))
                                OutlinedButton(onClick = { scope.launch { refresh() } }) { Text("Refresh gallery") }
                            }
                        }
                    }
                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(visible, key = { it.id }) { item ->
                            WallpaperCard(
                                item = item,
                                isSaved = item.id in savedIds,
                                onSave = {
                                    savedIds = if (item.id in savedIds) savedIds - item.id else savedIds + item.id
                                    storeSavedIds(context, savedIds)
                                },
                                onDownload = { downloadWallpaper(context, item) },
                                onSet = { previewWallpaper = item }
                            )
                        }
                    }
                }
            }
        }
        AnimatedVisibility(visible = showIntro, enter = fadeIn(tween(250)), exit = fadeOut(tween(450))) {
            Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(116.dp).graphicsLayer {
                        scaleX = introScale.value
                        scaleY = introScale.value
                        alpha = introAlpha.value
                    }.clip(RoundedCornerShape(32.dp)).background(Panel), contentAlignment = Alignment.Center) {
                        Text("DV", color = Violet, fontSize = 46.sp, fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.height(24.dp))
                    Text("DARK VISION AI", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("ENTER YOUR UNIVERSE", color = Violet, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(26.dp))
                    LinearProgressIndicator(color = Violet, trackColor = Panel, modifier = Modifier.width(132.dp))
                }
            }
        }
        previewWallpaper?.let { item ->
            androidx.compose.ui.window.Dialog(onDismissRequest = { previewWallpaper = null }) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Panel).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("WALLPAPER PREVIEW", color = Violet, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(12.dp))
                    AsyncImage(model = item.imageUrl, contentDescription = "Wallpaper preview", modifier = Modifier.fillMaxWidth().height(390.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.height(14.dp))
                    Text("Choose where to apply", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { setAsWallpaper(context, item, WallpaperManager.FLAG_SYSTEM); previewWallpaper = null }, modifier = Modifier.fillMaxWidth()) { Text("Set Home screen") }
                    OutlinedButton(onClick = { setAsWallpaper(context, item, WallpaperManager.FLAG_LOCK); previewWallpaper = null }, modifier = Modifier.fillMaxWidth()) { Text("Set Lock screen") }
                    TextButton(onClick = { setAsWallpaper(context, item, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK); previewWallpaper = null }) { Text("Set both screens") }
                    TextButton(onClick = { previewWallpaper = null }) { Text("Cancel") }
                }
            }
        }
        }
    }
}

@Composable
private fun WallpaperCard(
    item: WallpaperItem,
    isSaved: Boolean,
    onSave: () -> Unit,
    onDownload: () -> Unit,
    onSet: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column {
            AsyncImage(
                model = item.imageUrl,
                contentDescription = item.title,
                modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
                contentScale = ContentScale.Crop
            )
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.category, color = Violet, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(item.title, color = Color.White, fontSize = 12.sp, maxLines = 2)
                }
                IconButton(onClick = onSave) {
                    Icon(Icons.Default.Favorite, contentDescription = "Save wallpaper", tint = if (isSaved) Violet else Muted)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onDownload, modifier = Modifier.weight(1f)) { Text("Download", fontSize = 11.sp) }
                TextButton(onClick = onSet, modifier = Modifier.weight(1f)) { Text("Set wallpaper", fontSize = 11.sp) }
            }
        }
    }
}

private fun loadSavedIds(context: android.content.Context): Set<String> =
    context.getSharedPreferences("dark_vision", 0).getStringSet("saved_ids", emptySet())?.toSet() ?: emptySet()

private fun storeSavedIds(context: android.content.Context, ids: Set<String>) {
    context.getSharedPreferences("dark_vision", 0).edit().putStringSet("saved_ids", ids).apply()
}

private fun fetchImage(url: String): ByteArray {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20000
        readTimeout = 30000
    }
    return try {
        connection.inputStream.use { it.readBytes() }
    } finally {
        connection.disconnect()
    }
}

private fun downloadWallpaper(context: android.content.Context, item: WallpaperItem) {
    kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
        try {
            val bytes = withContext(Dispatchers.IO) { fetchImage(item.imageUrl) }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "DarkVision_${item.category}_${item.id}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DarkVisionAI")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create image file")
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("Could not save image")
            Toast.makeText(context, "Wallpaper saved to Pictures/DarkVisionAI", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}

private fun setAsWallpaper(context: android.content.Context, item: WallpaperItem, which: Int) {
    kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
        try {
            val bytes = withContext(Dispatchers.IO) { fetchImage(item.imageUrl) }
            val manager = WallpaperManager.getInstance(context)
            withContext(Dispatchers.IO) { manager.setStream(bytes.inputStream(), null, true, which) }
            Toast.makeText(context, "Wallpaper applied!", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Could not set wallpaper: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
