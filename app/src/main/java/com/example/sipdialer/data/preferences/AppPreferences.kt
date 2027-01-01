package com.example.sipdialer.data.preferences

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) { System("System default"), Light("Light"), Dark("Dark") }

/** Accent colours. Default keeps the original Abs Phone look. */
enum class AccentOption(val label: String, val light: Long, val dark: Long) {
    Default("Blue (default)", 0xFF3E91FF, 0xFF5AA4FF),
    Green("Green", 0xFF22A45D, 0xFF35C86B),
    Purple("Purple", 0xFF7C5CE0, 0xFF9C84F2),
    Orange("Orange", 0xFFF07C1B, 0xFFFF9A45),
    Pink("Pink", 0xFFE0457B, 0xFFF06C98),
    Teal("Teal", 0xFF0F9D98, 0xFF2CC2BC)
}

/** Launcher icons (activity-alias in the manifest). */
enum class AppIconOption(val label: String, val alias: String) {
    Default("Green (default)", ".LauncherDefault"),
    Blue("Blue", ".LauncherBlue"),
    Dark("Dark", ".LauncherDark")
}

/** App language. English is the default; Bengali only when chosen in Settings. */
enum class AppLanguage(val label: String) { English("English"), Bengali("বাংলা (Bengali)") }

enum class DtmfMethod(val label: String, val detail: String) {
    Rfc2833("RFC 2833", "In-band RTP events (recommended)"),
    SipInfo("SIP INFO", "Out-of-band SIP INFO messages")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    val keypadTones: Boolean = true,
    val keypadHaptics: Boolean = true,
    val dtmfMethod: DtmfMethod = DtmfMethod.Rfc2833,
    val echoCancellation: Boolean = true,
    val recordingDisclosureAccepted: Boolean = false,
    /** Keep the SIP connection alive in the background (foreground service). On by default, as in v2.1. */
    val backgroundOperation: Boolean = true,
    val favorites: Set<String> = emptySet(),
    /** Accent colour, launcher icon, custom ringtone (content URI; null = phone ringtone). */
    val accent: AccentOption = AccentOption.Default,
    val appIcon: AppIconOption = AppIconOption.Default,
    val ringtoneUri: String? = null,
    val ringtoneName: String? = null,
    /** True once the user chose not to see the recording notice again (shown before every recording until then). */
    val recNoticeShown: Boolean = false,
    /** Speed dial: key '2'..'9' -> "name|number". */
    val speedDial: Map<Char, String> = emptyMap(),
    val language: AppLanguage = AppLanguage.English,
    /** Optional amarip.net balance on the keypad and in the account screen. */
    val balanceEnabled: Boolean = false,
    /** Record every call automatically once it connects. Off by default; the user turns it on in Settings › Call recording. */
    val autoRecord: Boolean = false
)

/** App-wide, non-secret preferences, exposed as a [StateFlow] so the UI recomposes on change. */
object AppPreferences {
    private const val NAME = "abs_phone_prefs"
    private var prefs: SharedPreferences? = null
    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        prefs = p
        _settings.value = AppSettings(
            themeMode = enumOr(p.getString("theme", null), ThemeMode.System),
            dynamicColor = p.getBoolean("dynamic_color", false),
            keypadTones = p.getBoolean("keypad_tones", true),
            keypadHaptics = p.getBoolean("keypad_haptics", true),
            dtmfMethod = enumOr(p.getString("dtmf", null), DtmfMethod.Rfc2833),
            echoCancellation = p.getBoolean("echo_cancellation", true),
            recordingDisclosureAccepted = p.getBoolean("rec_disclosure", false),
            backgroundOperation = p.getBoolean("background_operation", true),
            favorites = p.getStringSet("favorites", emptySet())?.toSet().orEmpty(),
            accent = enumOr(p.getString("accent", null), AccentOption.Default),
            appIcon = enumOr(p.getString("app_icon", null), AppIconOption.Default),
            ringtoneUri = p.getString("ringtone_uri", null),
            ringtoneName = p.getString("ringtone_name", null),
            recNoticeShown = p.getBoolean("rec_notice_off", false),
            speedDial = ('2'..'9').mapNotNull { k -> p.getString("speed_$k", null)?.let { k to it } }.toMap(),
            language = enumOr(p.getString("language", null), AppLanguage.English),
            // Users who already saved a balance password (before this was optional) keep seeing it.
            balanceEnabled = if (p.contains("balance_enabled")) p.getBoolean("balance_enabled", false)
                else !context.applicationContext.getSharedPreferences("balance", Context.MODE_PRIVATE).getString("website_password_enc", null).isNullOrEmpty(),
            // New key: the v3.0 auto-record flag (which defaulted to on) is deliberately not reused.
            autoRecord = p.getBoolean("auto_record_v2", false)
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(v: String?, d: E): E =
        runCatching { enumValueOf<E>(v ?: d.name) }.getOrDefault(d)

    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        prefs?.edit()?.apply { block(); apply() }
    }

    fun setThemeMode(m: ThemeMode) { edit { putString("theme", m.name) }; _settings.value = _settings.value.copy(themeMode = m) }
    fun setDynamicColor(b: Boolean) { edit { putBoolean("dynamic_color", b) }; _settings.value = _settings.value.copy(dynamicColor = b) }
    fun setKeypadTones(b: Boolean) { edit { putBoolean("keypad_tones", b) }; _settings.value = _settings.value.copy(keypadTones = b) }
    fun setKeypadHaptics(b: Boolean) { edit { putBoolean("keypad_haptics", b) }; _settings.value = _settings.value.copy(keypadHaptics = b) }
    fun setDtmfMethod(m: DtmfMethod) { edit { putString("dtmf", m.name) }; _settings.value = _settings.value.copy(dtmfMethod = m) }
    fun setEchoCancellation(b: Boolean) { edit { putBoolean("echo_cancellation", b) }; _settings.value = _settings.value.copy(echoCancellation = b) }
    fun acceptRecordingDisclosure() { edit { putBoolean("rec_disclosure", true) }; _settings.value = _settings.value.copy(recordingDisclosureAccepted = true) }

    fun setBackgroundOperation(b: Boolean) { edit { putBoolean("background_operation", b) }; _settings.value = _settings.value.copy(backgroundOperation = b) }

    /** Remembers which runtime permissions were already requested, so dialogs are never repeated needlessly. */
    fun wasPermissionAsked(permission: String): Boolean = prefs?.getBoolean("asked_$permission", false) ?: false
    fun markPermissionsAsked(permissions: Collection<String>) { edit { permissions.forEach { putBoolean("asked_$it", true) } } }

    fun setAccent(a: AccentOption) { edit { putString("accent", a.name) }; _settings.value = _settings.value.copy(accent = a) }
    fun setAppIcon(a: AppIconOption) { edit { putString("app_icon", a.name) }; _settings.value = _settings.value.copy(appIcon = a) }
    fun setRingtone(uri: String?, name: String?) {
        edit { if (uri == null) { remove("ringtone_uri"); remove("ringtone_name") } else { putString("ringtone_uri", uri); putString("ringtone_name", name) } }
        _settings.value = _settings.value.copy(ringtoneUri = uri, ringtoneName = if (uri == null) null else name)
    }
    fun setLanguage(l: AppLanguage) { edit { putString("language", l.name) }; _settings.value = _settings.value.copy(language = l) }
    fun setBalanceEnabled(b: Boolean) { edit { putBoolean("balance_enabled", b) }; _settings.value = _settings.value.copy(balanceEnabled = b) }
    /** Whether the recording notice is shown before each recording (on until the user turns it off). */
    fun setRecNoticeEnabled(on: Boolean) { edit { putBoolean("rec_notice_off", !on) }; _settings.value = _settings.value.copy(recNoticeShown = !on) }
    fun setAutoRecord(b: Boolean) { edit { putBoolean("auto_record_v2", b) }; _settings.value = _settings.value.copy(autoRecord = b) }

    // ---------------- app opens, donate reminder and the incoming-call setup shown after an update
    fun appOpenCount(): Long = prefs?.getLong("open_count", 0L) ?: 0L
    /** Counts one use of the app (each time it comes to the foreground) and returns the new total. */
    fun countAppOpen(): Long { val n = appOpenCount() + 1; edit { putLong("open_count", n) }; return n }
    fun donateShownVersion(): Int = prefs?.getInt("donate_shown_version", 0) ?: 0
    fun markDonateShown(versionCode: Int) { edit { putInt("donate_shown_version", versionCode); putLong("donate_shown_at_open", appOpenCount()) } }
    fun donateShownAtOpen(): Long = prefs?.getLong("donate_shown_at_open", 0L) ?: 0L
    fun callSetupShownVersion(): Int = prefs?.getInt("call_setup_version", 0) ?: 0
    fun markCallSetupShown(versionCode: Int) { edit { putInt("call_setup_version", versionCode) } }

    fun markRecNoticeShown() { edit { putBoolean("rec_notice_off", true) }; _settings.value = _settings.value.copy(recNoticeShown = true) }

    /** Speed dial entry for [key] ('2'..'9'); null removes it. Stored as "name|number". */
    fun setSpeedDial(key: Char, name: String?, number: String?) {
        val cur = _settings.value.speedDial.toMutableMap()
        if (number.isNullOrBlank()) { cur.remove(key); edit { remove("speed_$key") } }
        else { val v = "${(name ?: "").replace("|", " ")}|$number"; cur[key] = v; edit { putString("speed_$key", v) } }
        _settings.value = _settings.value.copy(speedDial = cur)
    }

    /** Settings for backup files (no secrets). */
    fun exportMap(): Map<String, Any?> {
        val s = _settings.value
        return mapOf(
            "theme" to s.themeMode.name, "dynamic_color" to s.dynamicColor, "keypad_tones" to s.keypadTones,
            "keypad_haptics" to s.keypadHaptics, "dtmf" to s.dtmfMethod.name, "echo_cancellation" to s.echoCancellation,
            "background_operation" to s.backgroundOperation, "accent" to s.accent.name, "app_icon" to s.appIcon.name,
            "language" to s.language.name, "balance_enabled" to s.balanceEnabled, "auto_record_v2" to s.autoRecord
        )
    }

    fun importMap(m: org.json.JSONObject) {
        edit {
            m.optString("theme").takeIf { it.isNotEmpty() }?.let { putString("theme", it) }
            if (m.has("dynamic_color")) putBoolean("dynamic_color", m.optBoolean("dynamic_color"))
            if (m.has("keypad_tones")) putBoolean("keypad_tones", m.optBoolean("keypad_tones"))
            if (m.has("keypad_haptics")) putBoolean("keypad_haptics", m.optBoolean("keypad_haptics"))
            m.optString("dtmf").takeIf { it.isNotEmpty() }?.let { putString("dtmf", it) }
            if (m.has("echo_cancellation")) putBoolean("echo_cancellation", m.optBoolean("echo_cancellation"))
            if (m.has("background_operation")) putBoolean("background_operation", m.optBoolean("background_operation"))
            m.optString("accent").takeIf { it.isNotEmpty() }?.let { putString("accent", it) }
            m.optString("app_icon").takeIf { it.isNotEmpty() }?.let { putString("app_icon", it) }
            m.optString("language").takeIf { it.isNotEmpty() }?.let { putString("language", it) }
            if (m.has("balance_enabled")) putBoolean("balance_enabled", m.optBoolean("balance_enabled"))
            if (m.has("auto_record_v2")) putBoolean("auto_record_v2", m.optBoolean("auto_record_v2"))
        }
        reload()
    }

    private fun reload() {
        val p = prefs ?: return
        prefs = null
        init0(p)
    }

    private fun init0(p: SharedPreferences) {
        prefs = p
        _settings.value = _settings.value.copy(
            themeMode = enumOr(p.getString("theme", null), ThemeMode.System),
            dynamicColor = p.getBoolean("dynamic_color", false),
            keypadTones = p.getBoolean("keypad_tones", true),
            keypadHaptics = p.getBoolean("keypad_haptics", true),
            dtmfMethod = enumOr(p.getString("dtmf", null), DtmfMethod.Rfc2833),
            echoCancellation = p.getBoolean("echo_cancellation", true),
            backgroundOperation = p.getBoolean("background_operation", true),
            accent = enumOr(p.getString("accent", null), AccentOption.Default),
            appIcon = enumOr(p.getString("app_icon", null), AppIconOption.Default),
            speedDial = ('2'..'9').mapNotNull { k -> p.getString("speed_$k", null)?.let { k to it } }.toMap(),
            language = enumOr(p.getString("language", null), AppLanguage.English),
            balanceEnabled = p.getBoolean("balance_enabled", _settings.value.balanceEnabled),
            autoRecord = p.getBoolean("auto_record_v2", false)
        )
    }

    fun toggleFavorite(key: String) {
        val cur = _settings.value.favorites
        val next = if (key in cur) cur - key else cur + key
        edit { putStringSet("favorites", next) }
        _settings.value = _settings.value.copy(favorites = next)
    }
}
