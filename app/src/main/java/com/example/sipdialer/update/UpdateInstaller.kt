package com.example.sipdialer.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Progress of the in-app update download. */
sealed interface InstallState {
    data object Idle : InstallState
    /** [progress] is 0..1, or null while the size is unknown. */
    data class Downloading(val progress: Float?) : InstallState
    data class Ready(val file: File) : InstallState
    data class Failed(val message: String) : InstallState
}

/**
 * Downloads the update APK inside the app (with progress) and hands it to Android's installer.
 * Android itself checks the signature, so only an APK signed with the same key can replace the app.
 */
object UpdateInstaller {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state.asStateFlow()

    private fun dir(ctx: Context) = File(ctx.cacheDir, "updates").apply { mkdirs() }

    /** Starts the download, or installs straight away when this version is already downloaded. */
    fun start(context: Context, info: UpdateInfo) {
        val ctx = context.applicationContext
        val current = _state.value
        if (current is InstallState.Downloading) return
        if (current is InstallState.Ready && current.file.exists()) { install(ctx, current.file); return }
        job = io.launch {
            _state.value = InstallState.Downloading(null)
            val target = File(dir(ctx), "AbsPhone-${info.latestCode}.apk")
            val result = runCatching { download(info.apkUrl, target) }
            if (!isActive) return@launch
            result.onSuccess {
                val ok = verify(ctx, target)
                if (ok == null) {
                    _state.value = InstallState.Ready(target)
                    install(ctx, target)
                } else {
                    target.delete()
                    _state.value = InstallState.Failed(ok)
                }
            }.onFailure {
                target.delete()
                _state.value = InstallState.Failed("Download failed. Check your internet connection and try again.")
            }
        }
    }

    fun cancel() {
        job?.cancel()
        _state.value = InstallState.Idle
    }

    /** True when Android allows this app to install updates (Android 8+ asks once per app). */
    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** Opens Android's installer for a downloaded APK. */
    fun install(context: Context, file: File) {
        val ctx = context.applicationContext
        if (!canInstall(ctx)) { openInstallPermission(ctx); return }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
            .onFailure { _state.value = InstallState.Failed("Couldn't open the installer") }
    }

    private fun download(url: String, target: File) {
        var address = url
        var conn: HttpURLConnection
        var hops = 0
        while (true) {
            conn = (URL(address).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            if (code in 300..399 && hops < 5) {
                val next = conn.getHeaderField("Location") ?: break
                conn.disconnect(); address = URL(URL(address), next).toString(); hops++; continue
            }
            if (code != 200) { conn.disconnect(); error("HTTP $code") }
            break
        }
        try {
            val total = conn.contentLengthLong
            val tmp = File(target.parentFile, target.name + ".part")
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != lastPct) { lastPct = pct; _state.value = InstallState.Downloading(done.toFloat() / total) }
                        }
                    }
                }
            }
            if (total > 0 && tmp.length() != total) { tmp.delete(); error("Incomplete download") }
            target.delete()
            if (!tmp.renameTo(target)) error("Couldn't save the update")
        } finally {
            conn.disconnect()
        }
    }

    /** Returns null when the file is an Abs Phone APK newer than this one, otherwise a message. */
    private fun verify(ctx: Context, file: File): String? {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val info = runCatching { pm.getPackageArchiveInfo(file.path, 0) }.getOrNull()
            ?: return "The downloaded file is not a valid app"
        if (info.packageName != ctx.packageName) return "The downloaded file is not Abs Phone"
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        if (code <= UpdateChecker.installedCode(ctx)) return "This version is already installed"
        return null
    }
}
