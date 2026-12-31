package com.nexo.nativeapp

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.nexo.nativeapp.ui.components.GlassCard
import com.nexo.nativeapp.ui.components.NexoMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private data class NexoReleaseAsset(val name: String, val url: String, val size: Long)
private data class NexoRelease(
    val tag: String,
    val title: String,
    val notes: String,
    val prerelease: Boolean,
    val asset: NexoReleaseAsset,
)

@Composable
internal fun NativeUpdateCenter() {
    val context = LocalContext.current
    // Someone already on a beta should see newer betas without ticking the box.
    var includePreReleases by remember { mutableStateOf("-beta" in BuildConfig.VERSION_NAME) }
    var checkRequest by remember { mutableStateOf(0) }
    var downloadFailed by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<NexoRelease?>(null) }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var downloadId by remember { mutableStateOf<Long?>(null) }
    var downloadName by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadMessage by remember { mutableStateOf<String?>(null) }
    var readyFile by remember { mutableStateOf<File?>(null) }

    // Keyed, so a newer request cancels the older one and stale results cannot win.
    LaunchedEffect(includePreReleases, checkRequest) {
        checking = true
        error = null
        release = null
        try {
            release = withContext(Dispatchers.IO) { fetchNexoRelease(includePreReleases) }
            if (release == null) error = "No matching GitHub release with an APK was found."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "Could not check GitHub Releases. Check your internet connection and try again."
        }
        checking = false
    }

    LaunchedEffect(downloadId) {
        val id = downloadId ?: return@LaunchedEffect
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        while (true) {
            val snapshot = withContext(Dispatchers.IO) {
                manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
                    if (!cursor.moveToFirst()) null else {
                        val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val received = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        Triple(status, received, total)
                    }
                }
            }
            if (snapshot == null) {
                downloadMessage = "Download could not be found."
                downloadFailed = true
                break
            }
            val (status, received, total) = snapshot
            if (total > 0L) downloadProgress = (received.toFloat() / total).coerceIn(0f, 1f)
            when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val file = downloadName?.let {
                        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), it)
                    }
                    if (file != null && file.isFile && file.length() > 0L) {
                        readyFile = file
                        downloadProgress = 1f
                        downloadMessage = "Download complete. Ready to install."
                    } else {
                        downloadMessage = "Download finished, but the APK file is missing."
                        downloadFailed = true
                    }
                    break
                }
                DownloadManager.STATUS_FAILED -> {
                    downloadMessage = "Download failed. Please try again."
                    downloadFailed = true
                    break
                }
            }
            delay(450)
        }
    }

    val currentVersion = BuildConfig.VERSION_NAME
    val availableVersion = release?.tag?.removePrefix("v")
    val updateAvailable = availableVersion != null && compareNexoVersions(availableVersion, currentVersion) > 0

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard {
            Column(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(R.drawable.nexo_logo), "Nexo", Modifier.size(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Nexo Update", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Official releases from GitHub", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("Installed version", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(currentVersion, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includePreReleases, onCheckedChange = { includePreReleases = it })
                    Column {
                        Text("Include pre-releases", style = MaterialTheme.typography.bodyMedium)
                        Text("Also check beta and preview builds.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedButton(
                    onClick = { checkRequest++ },
                    enabled = !checking,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (checking) "Checking GitHub…" else "Check again") }
            }
        }

        if (checking) {
            GlassCard {
                Row(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text("Checking the latest Nexo release…")
                }
            }
        }
        error?.let { message ->
            GlassCard { Text(message, Modifier.padding(18.dp), color = MaterialTheme.colorScheme.error) }
        }
        release?.let { latest ->
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (updateAvailable) "Update available" else "You're up to date",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(latest.title.ifBlank { latest.tag }, style = MaterialTheme.typography.titleMedium)
                    Text(latest.tag, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    if (latest.prerelease) Text("Pre-release", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelMedium)
                    if (latest.notes.isNotBlank()) {
                        Text(latest.notes.take(900), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (updateAvailable) {
                        Text("APK size: ${latest.asset.size / (1024 * 1024)} MB", style = MaterialTheme.typography.labelMedium)
                        Button(
                            onClick = {
                                val fileName = "Nexo-${latest.tag.removePrefix("v")}.apk"
                                val request = DownloadManager.Request(Uri.parse(latest.asset.url))
                                    .setTitle("Nexo ${latest.tag}")
                                    .setDescription("Downloading the official Nexo update")
                                    .setMimeType("application/vnd.android.package-archive")
                                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                    .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
                                    .setAllowedOverMetered(true)
                                    .setAllowedOverRoaming(false)
                                // A leftover file would make DownloadManager pick another name,
                                // and the old file would then be offered for install.
                                File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName).delete()
                                downloadName = fileName
                                downloadFailed = false
                                downloadProgress = 0f
                                readyFile = null
                                downloadMessage = "Starting download…"
                                try {
                                    downloadId = (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                                } catch (_: Exception) {
                                    error = "Android could not start the download. Check that the system Download manager is enabled."
                                }
                            },
                            enabled = downloadId == null || readyFile != null || downloadFailed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (readyFile != null) "Download again" else "Download update") }
                    }
                }
            }
        }
        if (downloadId != null) {
            GlassCard {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("Nexo download", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth())
                    Text(downloadMessage ?: "Downloading official APK…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    readyFile?.let { file ->
                        Button(
                            onClick = {
                                runCatching { installNexoApk(context, file) }
                                    .onFailure { NexoMessages.show("Could not open the installer") }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Install update")
                        }
                    }
                }
            }
        }
    }
}

private fun fetchNexoRelease(includePreReleases: Boolean): NexoRelease? {
    val connection = (URL("https://api.github.com/repos/Erfanbsta/Nexo/releases?per_page=30").openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 25_000
        requestMethod = "GET"
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "Nexo-Android-Updater")
        setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
    }
    try {
        check(connection.responseCode == HttpURLConnection.HTTP_OK)
        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(2_000_001) }
        check(body.length <= 2_000_000) { "GitHub release response exceeded the size limit." }
        val releases = JSONArray(body)
        var newest: NexoRelease? = null
        for (index in 0 until releases.length()) {
            val item = releases.getJSONObject(index)
            if (item.optBoolean("draft", false)) continue
            val prerelease = item.optBoolean("prerelease", false)
            if (!includePreReleases && prerelease) continue
            val tag = item.optString("tag_name")
            if (tag.isBlank()) continue
            val assets = item.optJSONArray("assets") ?: continue
            // Prefer the APK matching this device's primary supported ABI.
            // Android lists the best/native ABI first (e.g. arm64-v8a); only
            // fall back to Universal if this release has no matching split.
            val assetByName = (0 until assets.length()).associate { assetIndex ->
                val asset = assets.getJSONObject(assetIndex)
                asset.optString("name") to asset
            }
            val deviceAbis = Build.SUPPORTED_ABIS.toList()
            val preferredNames = deviceAbis.map { abi -> "Nexo-$tag-$abi.apk" } +
                listOf("Nexo-$tag-universal.apk") +
                if ("arm64-v8a" in deviceAbis) listOf("Nexo-$tag.apk") else emptyList()
            var selected: NexoReleaseAsset? = null
            for (name in preferredNames.distinct()) {
                val asset = assetByName[name] ?: continue
                val assetUrl = asset.optString("browser_download_url")
                val size = asset.optLong("size", 0L)
                if (assetUrl.startsWith("https://github.com/") && size in 1..(250L * 1024L * 1024L)) {
                    selected = NexoReleaseAsset(name, assetUrl, size)
                    break
                }
            }
            val newerThanFound = newest?.let { compareNexoVersions(tag.removePrefix("v"), it.tag.removePrefix("v")) > 0 } ?: true
            if (selected != null && newerThanFound) {
                newest = NexoRelease(
                    tag = tag,
                    title = item.optString("name", tag),
                    notes = item.optString("body", "").trim(),
                    prerelease = prerelease,
                    asset = selected,
                )
            }
        }
        return newest
    } finally {
        connection.disconnect()
    }
}

private fun compareNexoVersions(left: String, right: String): Int {
    fun parse(value: String): Pair<List<Int>, Int?>? {
        val match = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)(?:-beta\\.(\\d+))?$").matchEntire(value) ?: return null
        val core = (1..3).map { match.groupValues[it].toIntOrNull() ?: 0 }
        val beta = match.groupValues[4].takeIf { it.isNotEmpty() }?.toIntOrNull()
        return core to beta
    }
    val a = parse(left) ?: return 0
    val b = parse(right) ?: return 0
    for (index in 0..2) {
        val result = a.first[index].compareTo(b.first[index])
        if (result != 0) return result
    }
    val leftBeta = a.second
    val rightBeta = b.second
    return when {
        leftBeta == null && rightBeta == null -> 0
        leftBeta == null -> 1
        rightBeta == null -> -1
        else -> leftBeta.compareTo(rightBeta)
    }
}

private fun installNexoApk(context: Context, apk: File) {
    if (!apk.isFile || apk.length() <= 0L) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return
    }
    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", apk)
    val installIntent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(installIntent)
}
