package com.frenchprep.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Release(val version: String, val notes: String, val apkUrl: String, val pageUrl: String)

/** Checks the latest GitHub release. Tags look like "v1.2". */
object Updates {
    /** Result of the last check this session: null = not checked yet. */
    var latest by mutableStateOf<Release?>(null)
    var checked by mutableStateOf(false)
    var dismissed by mutableStateOf(false)

    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        try {
            val c = URL("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.connectTimeout = 8000; c.readTimeout = 8000
            if (c.responseCode != 200) return@withContext null
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val tag = o.getString("tag_name").removePrefix("v")
            val assets = o.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk") }?.getString("browser_download_url")
            val page = o.getString("html_url")
            if (isNewer(tag, BuildConfig.VERSION_NAME)) Release(tag, o.optString("body"), apk ?: page, page) else null
        } catch (e: Exception) { null }
    }

    fun isNewer(remote: String, local: String): Boolean {
        val r = remote.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val l = local.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }; val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
}

/** Checks once per app start and shows a popup when a newer version is on GitHub. */
@Composable
fun UpdatePopup() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        if (!Updates.checked) { Updates.latest = Updates.check(); Updates.checked = true }
    }
    val r = Updates.latest ?: return
    if (Updates.dismissed) return
    AlertDialog(
        onDismissRequest = { Updates.dismissed = true },
        title = { Text("Update available: v${r.version}") },
        text = {
            Text((if (r.notes.isBlank()) "A new version of the app is ready." else r.notes) +
                "\n\nYou have v${BuildConfig.VERSION_NAME}. Tap Download, then open the file to install. Your progress is kept.",
                Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()))
        },
        confirmButton = {
            Button(onClick = {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.apkUrl)))
                Updates.dismissed = true
            }) { Text("Download") }
        },
        dismissButton = { TextButton(onClick = { Updates.dismissed = true }) { Text("Later") } },
    )
}
