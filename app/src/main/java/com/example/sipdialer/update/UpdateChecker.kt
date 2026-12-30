package com.example.sipdialer.update

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Self-hosted update check. The public GitHub repo holds version.json:
 *
 * {
 *   "latestVersionCode": 5, "latestVersionName": "3.0",
 *   "minVersionCode": 5,
 *   "apkUrl": "https://github.com/absmehedi/AbsPhone/releases/latest/download/AbsPhone.apk",
 *   "changelog": "What's new…"
 * }
 *
 * installed < minVersionCode  -> the app is blocked until updated (forced update)
 * installed < latestVersionCode -> a dismissible "update available" prompt
 * The last answer is cached, so a forced update also holds offline.
 */
data class UpdateInfo(
    val latestCode: Long,
    val latestName: String,
    val minCode: Long,
    val apkUrl: String,
    val changelog: String
)

sealed interface UpdateState {
    data object None : UpdateState
    data class Optional(val info: UpdateInfo) : UpdateState
    data class Forced(val info: UpdateInfo) : UpdateState
}

object UpdateChecker {
    const val VERSION_URL = "https://raw.githubusercontent.com/absmehedi/AbsPhone/main/version.json"
    const val RELEASES_PAGE = "https://github.com/absmehedi/AbsPhone/releases/latest"
    private const val PREFS = "update_check"
    private const val MIN_GAP_MS = 60 * 60 * 1000L

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Versions the user chose "Later" for in this session. */
    private val dismissed = mutableSetOf<Long>()
    @Volatile private var lastCheckMs = 0L

    fun installedCode(ctx: Context): Long = runCatching {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }.getOrDefault(0L)

    /** Applies the cached answer at once, then refreshes from GitHub (at most once an hour unless [force]). */
    fun check(context: Context, force: Boolean = false) {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString("json", null)?.let { cached -> parse(cached)?.let { publish(ctx, it) } }
        val now = System.currentTimeMillis()
        if (!force && now - lastCheckMs < MIN_GAP_MS) return
        lastCheckMs = now
        io.launch {
            val body = runCatching { fetch(VERSION_URL) }.getOrNull() ?: return@launch
            val info = parse(body) ?: return@launch
            prefs.edit().putString("json", body).apply()
            publish(ctx, info)
        }
    }

    sealed interface ManualResult {
        data object UpToDate : ManualResult
        data object UpdateFound : ManualResult
        data object Failed : ManualResult
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Settings > Check for updates. Always asks GitHub (no hourly limit) and reports back on the
     * main thread: up to date, an update (the update dialog / screen is shown), or a failure.
     */
    fun checkManually(context: Context, onResult: (ManualResult) -> Unit) {
        val ctx = context.applicationContext
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        lastCheckMs = System.currentTimeMillis()
        io.launch {
            val body = runCatching { fetch(VERSION_URL) }.getOrNull()
            val info = body?.let { parse(it) }
            main.post {
                if (info == null) { onResult(ManualResult.Failed); return@post }
                prefs.edit().putString("json", body).apply()
                // A manual check shows the prompt again even if "Later" was chosen before.
                dismissed.remove(info.latestCode)
                publish(ctx, info)
                onResult(if (_state.value == UpdateState.None) ManualResult.UpToDate else ManualResult.UpdateFound)
            }
        }
    }

    fun dismissOptional() {
        val s = _state.value
        if (s is UpdateState.Optional) {
            dismissed += s.info.latestCode
            _state.value = UpdateState.None
        }
    }

    private fun publish(ctx: Context, info: UpdateInfo) {
        val installed = installedCode(ctx)
        _state.value = when {
            installed < info.minCode -> UpdateState.Forced(info)
            installed < info.latestCode && info.latestCode !in dismissed -> UpdateState.Optional(info)
            else -> UpdateState.None
        }
    }

    private fun fetch(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            useCaches = false
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(json: String): UpdateInfo? = runCatching {
        val o = JSONObject(json)
        UpdateInfo(
            latestCode = o.getLong("latestVersionCode"),
            latestName = o.optString("latestVersionName", ""),
            minCode = o.optLong("minVersionCode", 0L),
            apkUrl = o.optString("apkUrl", RELEASES_PAGE).ifBlank { RELEASES_PAGE },
            changelog = o.optString("changelog", "")
        )
    }.getOrNull()
}
