package com.digitalcraft.aiwallpaper

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class VideoGenerationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VideoGeneratorScreen() }
    }
}

@Composable
private fun VideoGeneratorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var status by remember { mutableStateOf("Choose text-to-video or image-to-video.") }
    var busy by remember { mutableStateOf(false) }
    var videoUrl by remember { mutableStateOf<String?>(null) }
    var ratio by remember { mutableStateOf("9:16") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { imageUri = it }
    MaterialTheme(colorScheme = darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF9B7BFF))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("AI VIDEO STUDIO", color = MaterialTheme.colorScheme.primary)
            Text("Create a video", style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.fillMaxWidth(), minLines = 4, label = { Text("Video / motion prompt") })
            OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Text(if (imageUri == null) "Choose image (optional)" else "Image selected — change") }
            Text(if (imageUri == null) "Text-to-Video mode" else "Image-to-Video mode")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(selected = ratio == "9:16", onClick = { ratio = "9:16" }, label = { Text("Portrait 9:16") })
                FilterChip(selected = ratio == "16:9", onClick = { ratio = "16:9" }, label = { Text("Landscape 16:9") })
            }
            Button(onClick = {
                if (prompt.isBlank() && imageUri == null) { Toast.makeText(context, "Enter prompt or choose image", Toast.LENGTH_SHORT).show(); return@Button }
                scope.launch {
                    busy = true; videoUrl = null; status = "Submitting request..."
                    try {
                        val jobId = withContext(Dispatchers.IO) { submitVideoJob(context, prompt, imageUri, ratio) }
                        status = "Queued. Video rendering can take several minutes."
                        var finished = false
                        repeat(150) {
                            if (!finished) {
                                delay(6000)
                                val result = withContext(Dispatchers.IO) { checkVideoJob(jobId) }
                                status = result.optString("message", result.optString("status"))
                                when (result.optString("status")) {
                                    "completed" -> {
                                        val path = result.optString("video_url")
                                        videoUrl = if (path.startsWith("http")) path else "https://dark-vision-ai-backend.onrender.com" + path
                                        finished = true
                                    }
                                    "failed" -> throw IllegalStateException(status)
                                }
                            }
                        }
                        if (!finished) throw IllegalStateException("Rendering timed out. Try again later.")
                        status = "Video generated successfully."
                    } catch (e: Exception) { status = e.message ?: "Video generation failed" }
                    finally { busy = false }
                }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Generating..." else "Generate Video") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(status)
            videoUrl?.let { url ->
                Button(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/mp4")) }, modifier = Modifier.fillMaxWidth()) { Text("Open generated video") }
            }
            Text("Google Veo video generation may incur API charges. Access depends on your Google account and model availability.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun submitVideoJob(context: android.content.Context, prompt: String, uri: Uri?, ratio: String): String {
    val boundary = "----DarkVision" + UUID.randomUUID().toString()
    val connection = (URL("https://dark-vision-ai-backend.onrender.com/video/generate").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"; doOutput = true; connectTimeout = 30000; readTimeout = 60000
        setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
    }
    try {
        connection.outputStream.use { out ->
            fun field(name: String, value: String) {
                out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n").toByteArray())
            }
            field("prompt", prompt); field("aspect_ratio", ratio)
            uri?.let {
                val bytes = context.contentResolver.openInputStream(it)?.use { stream -> stream.readBytes() } ?: throw IllegalStateException("Cannot read selected image")
                val mime = context.contentResolver.getType(it) ?: "image/jpeg"
                out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"image\"; filename=\"input.jpg\"\r\nContent-Type: " + mime + "\r\n\r\n").toByteArray())
                out.write(bytes); out.write("\r\n".toByteArray())
            }
            out.write(("--" + boundary + "--\r\n").toByteArray())
        }
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream).bufferedReader().use { it.readText() }
        if (code !in 200..299) throw IllegalStateException("Video API " + code + ": " + body)
        return JSONObject(body).getString("job_id")
    } finally { connection.disconnect() }
}

private fun checkVideoJob(jobId: String): JSONObject {
    val connection = (URL("https://dark-vision-ai-backend.onrender.com/video/status/" + jobId).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20000; readTimeout = 30000
    }
    return try {
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream).bufferedReader().use { it.readText() }
        if (code !in 200..299) throw IllegalStateException("Status API " + code + ": " + body)
        JSONObject(body)
    } finally { connection.disconnect() }
}
