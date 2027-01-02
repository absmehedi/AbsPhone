package com.example.sipdialer.sip

import android.content.Context
import android.util.Log
import com.example.sipdialer.data.contacts.PhoneNumbers
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.data.preferences.DtmfMethod
import com.example.sipdialer.security.SecureStore
import com.example.sipdialer.balance.BalanceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.linphone.core.Account
import org.linphone.core.AudioDevice
import org.linphone.core.Call
import org.linphone.core.CallLog
import org.linphone.core.Core
import org.linphone.core.CoreListenerStub
import org.linphone.core.Factory
import org.linphone.core.LogLevel
import org.linphone.core.Reason
import org.linphone.core.RegistrationState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RegistrationUiState(val label: String) {
    Unregistered("Offline"),
    Registering("Registering"),
    Registered("Registered"),
    Failed("Registration failed")
}

enum class CallUiState { Idle, Incoming, Outgoing, Ringing, Connected, OnHold }

enum class CallDirection { Incoming, Outgoing }

/** Where call audio goes. Bluetooth means a hands-free (HFP/SCO) headset, never A2DP music output. */
enum class AudioRoute(val label: String) { Earpiece("Phone"), Speaker("Speaker"), Bluetooth("Bluetooth"), Wired("Wired headset") }

data class AudioRouteOption(val route: AudioRoute, val name: String)

data class CallHistoryItem(
    val id: String,
    val number: String,
    val displayName: String?,
    val uri: String,
    val direction: CallDirection,
    val missed: Boolean,
    val declined: Boolean,
    val durationSec: Int,
    val timestampMs: Long
) {
    val outgoing: Boolean get() = direction == CallDirection.Outgoing
}

data class RecordingItem(
    val name: String,
    val path: String,
    val party: String,
    val modifiedMs: Long,
    val sizeBytes: Long
)

data class AccountSummary(val id: String, val user: String, val domain: String, val active: Boolean) {
    val label: String get() = if (user.isBlank()) "Not set up" else "$user@$domain"
}

/**
 * Live call quality from Linphone's media statistics. [bars] is 0..4, or null when the engine has
 * no data yet (the UI then shows a neutral state instead of pretending full signal).
 */
data class CallQuality(
    val bars: Int?,
    val quality: Float,
    val lossPct: Float,
    val jitterMs: Float,
    val rttMs: Float,
    val downKbps: Float,
    val upKbps: Float
)

data class SipUiState(
    val registration: RegistrationUiState = RegistrationUiState.Unregistered,
    val registrationMessage: String = "",
    val accountUser: String = "",
    val accountDomain: String = "",
    val accountTransport: SipTransport = SipTransport.UDP,
    val accountPort: Int = 5060,
    val callState: CallUiState = CallUiState.Idle,
    val remoteParty: String = "",
    val remoteNumber: String = "",
    val isIncoming: Boolean = false,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isOnHold: Boolean = false,
    val isRecording: Boolean = false,
    val audioRoute: AudioRoute = AudioRoute.Earpiece,
    val audioRoutes: List<AudioRouteOption> = emptyList(),
    val accounts: List<AccountSummary> = emptyList(),
    /** Second call (Add call): the party not currently in focus, or null. */
    val otherParty: String = "",
    val otherNumber: String = "",
    val otherState: CallUiState? = null,
    val inConference: Boolean = false,
    val lastCallError: String? = null,
    val callHistory: List<CallHistoryItem> = emptyList(),
    val recordings: List<RecordingItem> = emptyList(),
    val message: String? = null
)

/**
 * Singleton wrapper around the Linphone [Core]. All calls must be made from the main thread
 * (Linphone delivers its listener callbacks on the main thread as well).
 * The SIP password is stored encrypted with an Android Keystore key, never in plaintext.
 */
object SipManager {
    private const val TAG = "SipManager"
    private const val PREFS = "sip_account"
    private const val SETTINGS_PREFS = "sip_settings"
    private const val ACCOUNTS_PREFS = "sip_accounts"
    private const val KEY_PASSWORD_ENC = "password_enc"

    private var appContext: Context? = null
    private var core: Core? = null
    private var activeCall: Call? = null
    /** The other call while two calls exist (held, or both in a local conference). */
    private var otherCall: Call? = null
    private var recordingHandled = false
    private var currentRecordingPath: String? = null
    private var callLogIndex: Map<String, CallLog> = emptyMap()
    /** Decrypted account kept in memory so dialing never waits for the Keystore. */
    @Volatile private var cachedAccount: SipAccountConfig? = null
    private val io = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    private val _state = MutableStateFlow(SipUiState())
    val state: StateFlow<SipUiState> = _state.asStateFlow()

    private val coreListener = object : CoreListenerStub() {
        override fun onAccountRegistrationStateChanged(
            core: Core,
            account: Account,
            state: RegistrationState?,
            message: String
        ) {
            val ui = when (state) {
                RegistrationState.Ok -> RegistrationUiState.Registered
                RegistrationState.Progress, RegistrationState.Refreshing -> RegistrationUiState.Registering
                RegistrationState.Failed -> RegistrationUiState.Failed
                else -> RegistrationUiState.Unregistered
            }
            _state.update {
                it.copy(
                    registration = ui,
                    registrationMessage = if (ui == RegistrationUiState.Failed) friendlyError(message) else ""
                )
            }
            // A call tapped while the account was (re)connecting goes out as soon as it is registered,
            // or at once if registration failed (the call then shows the server's real answer).
            if (pendingDial != null && (ui == RegistrationUiState.Registered || ui == RegistrationUiState.Failed)) firePendingDial()
        }

        override fun onCallStateChanged(core: Core, call: Call, state: Call.State?, message: String) {
            if (state != null) handleCallState(core, call, state)
        }

        // Linphone rebuilds its sound-device list when a headset connects or disconnects.
        override fun onAudioDevicesListUpdated(core: Core) = onAudioDevicesChanged()

        override fun onAudioDeviceChanged(core: Core, audioDevice: AudioDevice) = syncRouteFromCore()

        override fun onTransferStateChanged(core: Core, transfered: Call, callState: Call.State?) {
            when (callState) {
                Call.State.Connected -> {
                    postMessage("Call transferred")
                    // The transferred leg is no longer needed once the target answered.
                    if (transfered.state != Call.State.End && transfered.state != Call.State.Released) runCatching { transfered.terminate() }
                }
                Call.State.Error -> postMessage("Transfer failed")
                else -> Unit
            }
        }
    }

    private fun friendlyError(raw: String): String = when {
        raw.contains("401") || raw.contains("403") || raw.contains("Unauthorized", true) || raw.contains("Forbidden", true) ->
            "Wrong username or password ($raw)"
        raw.contains("timeout", true) || raw.contains("408") -> "Server did not respond ($raw)"
        raw.isBlank() -> "Registration failed"
        else -> raw
    }

    // ------------------------------------------------------------------ lifecycle

    val isStarted: Boolean get() = core != null

    fun init(context: Context) {
        if (core != null) return
        val ctx = context.applicationContext
        appContext = ctx
        AppPreferences.init(ctx)
        com.example.sipdialer.ui.i18n.I18n.init(ctx)
        com.example.sipdialer.data.blocking.CallBlocker.init(ctx)
        val factory = Factory.instance()
        // Verbose SIP logs would contain authentication headers, so keep the SDK quiet.
        factory.setDebugMode(false, "AbsPhone")
        factory.loggingService.setLogLevel(LogLevel.Error)
        val c = factory.createCore(null, null, ctx)
        c.addListener(coreListener)
        c.isKeepAliveEnabled = true
        c.isNativeRingingEnabled = true
        core = c
        c.start()
        applyAudioSettings()

        // Contacts are needed by the call-blocking "not in contacts" rule even when no screen is open.
        io.launch { runCatching { com.example.sipdialer.data.contacts.ContactsRepository.refresh(ctx) } }

        refreshCallHistory()
        refreshRecordings()
        knownRoutes = availableRoutes().map { it.route }.toSet()
        _state.update { it.copy(audioRoutes = availableRoutes()) }
        runCatching {
            ctx.getSystemService(android.media.AudioManager::class.java)
                ?.registerAudioDeviceCallback(androidDeviceCallback, mainHandler)
        }
        registerNetworkCallback(ctx)

        val saved = savedAccount()
        publishAccounts()
        publishAccount(saved)
        if (saved.validate() == null) applyRegistration(saved)
    }

    /** Applies DTMF transport and echo cancellation from the user's settings. */
    fun applyAudioSettings() {
        val c = core ?: return
        val s = AppPreferences.settings.value
        c.useRfc2833ForDtmf = s.dtmfMethod == DtmfMethod.Rfc2833
        c.useInfoForDtmf = s.dtmfMethod == DtmfMethod.SipInfo
        c.isEchoCancellationEnabled = s.echoCancellation
        // A custom ringtone is played by the app itself; otherwise the phone's ringtone.
        c.isNativeRingingEnabled = !usesCustomRingtone()
    }

    private fun usesCustomRingtone(): Boolean =
        AppPreferences.settings.value.ringtoneUri != null

    private var ringtone: android.media.Ringtone? = null

    private fun startCustomRing() {
        if (!usesCustomRingtone()) return
        val ctx = appContext ?: return
        val am = ctx.getSystemService(android.media.AudioManager::class.java)
        if (am != null && am.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL) return
        stopCustomRing()
        ringtone = runCatching {
            android.media.RingtoneManager.getRingtone(ctx, android.net.Uri.parse(AppPreferences.settings.value.ringtoneUri))?.apply {
                audioAttributes = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                if (android.os.Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        }.getOrNull()
    }

    private fun stopCustomRing() {
        ringtone?.let { runCatching { it.stop() } }
        ringtone = null
    }

    // ------------------------------------------------------------------ account

    /** One stored SIP account. [enc] is the Keystore-encrypted password. */
    private data class StoredAccount(val id: String, val cfg: SipAccountConfig, val enc: String)

    private var accountList: MutableList<StoredAccount>? = null
    private var activeAccountId: String? = null

    /** Reads the single account written by v3.0 and earlier (migrated once into the account list). */
    private fun legacyAccount(ctx: Context): SipAccountConfig {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val transport = runCatching {
            SipTransport.valueOf(p.getString("transport", SipTransport.UDP.name) ?: SipTransport.UDP.name)
        }.getOrDefault(SipTransport.UDP)
        val legacy = p.getString("password", null)
        val password = legacy ?: SecureStore.decrypt(p.getString(KEY_PASSWORD_ENC, null)).orEmpty()
        return SipAccountConfig(
            username = p.getString("username", "").orEmpty(),
            password = password,
            domain = p.getString("domain", "").orEmpty(),
            port = p.getInt("port", transport.defaultPort),
            transport = transport
        )
    }

    private fun accounts(): MutableList<StoredAccount> {
        accountList?.let { return it }
        val ctx = appContext ?: return mutableListOf()
        val p = ctx.getSharedPreferences(ACCOUNTS_PREFS, Context.MODE_PRIVATE)
        val list = mutableListOf<StoredAccount>()
        val json = p.getString("list", null)
        if (json == null) {
            val old = legacyAccount(ctx)
            if (old.username.isNotBlank() || old.domain.isNotBlank()) {
                val enc = SecureStore.encrypt(old.password)
                if (enc != null) {
                    list += StoredAccount("acc1", old, enc)
                    activeAccountId = "acc1"
                }
            }
            accountList = list
            if (persistAccounts()) ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        } else {
            runCatching {
                val a = org.json.JSONArray(json)
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    val t = runCatching { SipTransport.valueOf(o.optString("transport", "UDP")) }.getOrDefault(SipTransport.UDP)
                    val enc = o.optString("password_enc", "")
                    list += StoredAccount(
                        o.getString("id"),
                        SipAccountConfig(o.optString("username"), SecureStore.decrypt(enc).orEmpty(), o.optString("domain"), o.optInt("port", t.defaultPort), t),
                        enc
                    )
                }
            }
            activeAccountId = p.getString("active", null)?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
            accountList = list
        }
        return list
    }

    private fun persistAccounts(): Boolean {
        val ctx = appContext ?: return false
        val list = accountList ?: return false
        val a = org.json.JSONArray()
        list.forEach { s ->
            a.put(org.json.JSONObject().put("id", s.id).put("username", s.cfg.username).put("domain", s.cfg.domain)
                .put("port", s.cfg.port).put("transport", s.cfg.transport.name).put("password_enc", s.enc))
        }
        return ctx.getSharedPreferences(ACCOUNTS_PREFS, Context.MODE_PRIVATE).edit()
            .putString("list", a.toString()).putString("active", activeAccountId).commit()
    }

    private fun publishAccounts() {
        val list = accounts()
        _state.update { st ->
            st.copy(accounts = list.map { AccountSummary(it.id, it.cfg.username, it.cfg.domain, it.id == activeAccountId) })
        }
    }

    /** The account in use (the only one for free users). */
    fun savedAccount(): SipAccountConfig {
        cachedAccount?.let { return it }
        val list = accounts()
        return (list.firstOrNull { it.id == activeAccountId }?.cfg ?: SipAccountConfig()).also { cachedAccount = it }
    }

    fun accountById(id: String): SipAccountConfig? = accounts().firstOrNull { it.id == id }?.cfg

    /** Saves [cfg] as the active account (creating the first account when there is none). */
    private fun saveAccount(cfg: SipAccountConfig): Boolean {
        val enc = SecureStore.encrypt(cfg.password) ?: return false
        val list = accounts()
        val idx = list.indexOfFirst { it.id == activeAccountId }
        if (idx >= 0) list[idx] = list[idx].copy(cfg = cfg, enc = enc)
        else { val id = "acc" + System.currentTimeMillis(); list += StoredAccount(id, cfg, enc); activeAccountId = id }
        cachedAccount = cfg
        val ok = persistAccounts()
        publishAccounts()
        return ok
    }

    /** Adds another SIP account. Returns false when refused. */
    fun addAccount(cfg: SipAccountConfig, makeActive: Boolean = true): Boolean {
        val list = accounts()
        cfg.validate()?.let { postMessage(it); return false }
        val enc = SecureStore.encrypt(cfg.password) ?: run { postMessage("Could not store the password securely"); return false }
        val id = "acc" + System.currentTimeMillis()
        list += StoredAccount(id, cfg, enc)
        persistAccounts()
        publishAccounts()
        if (makeActive || list.size == 1) switchAccount(id) else postMessage("Account added")
        return true
    }

    /** Edits a stored account; editing the active one re-registers it. */
    fun updateAccount(id: String, cfg: SipAccountConfig) {
        if (id == activeAccountId) { register(cfg); return }
        cfg.validate()?.let { postMessage(it); return }
        val list = accounts()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        val enc = SecureStore.encrypt(cfg.password) ?: run { postMessage("Could not store the password securely"); return }
        list[idx] = list[idx].copy(cfg = cfg, enc = enc)
        persistAccounts(); publishAccounts()
        postMessage("Account saved")
    }

    fun switchAccount(id: String) {
        if (activeCall != null) { postMessage("Finish the call before switching accounts"); return }
        val target = accounts().firstOrNull { it.id == id } ?: return
        activeAccountId = id
        cachedAccount = target.cfg
        persistAccounts()
        publishAccounts()
        publishAccount(target.cfg)
        if (target.cfg.validate() == null) applyRegistration(target.cfg)
    }

    fun deleteAccount(id: String) {
        if (activeCall != null) { postMessage("Finish the call first"); return }
        val list = accounts()
        if (list.none { it.id == id }) return
        list.removeAll { it.id == id }
        if (id == activeAccountId) {
            val next = list.firstOrNull()
            activeAccountId = next?.id
            cachedAccount = next?.cfg ?: SipAccountConfig()
            persistAccounts(); publishAccounts()
            if (next != null) switchAccount(next.id) else {
                core?.clearAccounts(); core?.clearAllAuthInfo()
                publishAccount(SipAccountConfig())
                _state.update { it.copy(registration = RegistrationUiState.Unregistered, registrationMessage = "") }
            }
        } else { persistAccounts(); publishAccounts() }
        postMessage("Account deleted")
    }

    /** Backup: accounts as JSON; passwords only when the user chose to include them. */
    fun exportAccounts(includePasswords: Boolean): org.json.JSONArray {
        val a = org.json.JSONArray()
        accounts().forEach { s ->
            val o = org.json.JSONObject().put("username", s.cfg.username).put("domain", s.cfg.domain)
                .put("port", s.cfg.port).put("transport", s.cfg.transport.name).put("active", s.id == activeAccountId)
            if (includePasswords) o.put("password", s.cfg.password)
            a.put(o)
        }
        return a
    }

    /** Restore: adds accounts that are not there yet (same user@domain is updated). Returns how many. */
    fun importAccounts(a: org.json.JSONArray): Int {
        val list = accounts()
        var n = 0
        var activate: String? = null
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val t = runCatching { SipTransport.valueOf(o.optString("transport", "UDP")) }.getOrDefault(SipTransport.UDP)
            val user = o.optString("username"); val dom = o.optString("domain")
            if (user.isBlank() || dom.isBlank()) continue
            val existing = list.indexOfFirst { it.cfg.username == user && it.cfg.domain == dom }
            val pw = if (o.has("password")) o.optString("password") else list.getOrNull(existing)?.cfg?.password.orEmpty()
            val cfg = SipAccountConfig(user, pw, dom, o.optInt("port", t.defaultPort), t)
            val enc = SecureStore.encrypt(pw) ?: continue
            val id = if (existing >= 0) { list[existing] = list[existing].copy(cfg = cfg, enc = enc); list[existing].id }
                else { val nid = "acc" + System.currentTimeMillis() + "_" + i; list += StoredAccount(nid, cfg, enc); nid }
            if (o.optBoolean("active")) activate = id
            n++
        }
        persistAccounts(); publishAccounts()
        (activate ?: activeAccountId ?: list.firstOrNull()?.id)?.let { if (activeCall == null) switchAccount(it) }
        return n
    }

    private fun publishAccount(cfg: SipAccountConfig) = _state.update {
        it.copy(
            accountUser = cfg.username,
            accountDomain = cfg.domain,
            accountTransport = cfg.transport,
            accountPort = cfg.port
        )
    }

    fun register(config: SipAccountConfig) {
        val c = core
        if (c == null) {
            postMessage("SIP engine is not started")
            return
        }
        config.validate()?.let { postMessage(it); return }
        if (!saveAccount(config)) {
            postMessage("Could not store the password securely")
            return
        }
        publishAccount(config)
        applyRegistration(config)
    }

    /** Points the Linphone core at [config] (one registered account at a time). */
    private fun applyRegistration(config: SipAccountConfig) {
        val c = core ?: return
        val factory = Factory.instance()
        val identity = factory.createAddress("sip:${config.username}@${config.domain}")
        val server = factory.createAddress(
            "sip:${config.domain}:${config.port};transport=${config.transport.name.lowercase(Locale.ROOT)}"
        )
        if (identity == null || server == null) {
            postMessage("Invalid account settings")
            return
        }

        c.clearAccounts()
        c.clearAllAuthInfo()
        c.addAuthInfo(
            factory.createAuthInfo(config.username, null, config.password, null, null, config.domain)
        )

        val params = c.createAccountParams()
        params.setIdentityAddress(identity)
        params.setServerAddress(server)
        params.setRegisterEnabled(true)
        val account = c.createAccount(params)
        c.addAccount(account)
        c.setDefaultAccount(account)

        _state.update { it.copy(registration = RegistrationUiState.Registering, registrationMessage = "") }
    }

    /** Sends an un-REGISTER (expires=0) for the current account and keeps the settings. */
    fun unregister() {
        val c = core ?: return
        val account = c.defaultAccount
        if (account == null) {
            _state.update { it.copy(registration = RegistrationUiState.Unregistered) }
            return
        }
        val p = account.params.clone()
        p.setRegisterEnabled(false)
        account.params = p
    }

    /** Re-registers: refreshes the existing account, or registers the saved one. */
    fun reconnect() {
        val c = core ?: return
        val account = c.defaultAccount
        if (account != null && account.params.isRegisterEnabled) {
            c.refreshRegisters()
            _state.update { it.copy(registration = RegistrationUiState.Registering, registrationMessage = "") }
        } else {
            val saved = savedAccount()
            if (saved.validate() == null) register(saved) else postMessage("Set up your SIP account first")
        }
    }

    // ------------------------------------------------------------------ app visibility & background operation

    /** True while any Abs Phone screen is visible. */
    @Volatile var appVisible = false
        private set
    private var pausedForBackground = false

    val hasActiveCall: Boolean get() = activeCall != null

    fun onAppForeground() {
        appVisible = true
        if (pausedForBackground) {
            pausedForBackground = false
            reconnect()
        } else {
            // A registration that expired while the app was away is renewed now, before the first call.
            runCatching { core?.ensureRegistered() }
        }
        appContext?.let { SipCallService.syncWithSettings(it) }
    }

    fun onAppBackground() {
        appVisible = false
        if (!AppPreferences.settings.value.backgroundOperation && activeCall == null) pauseForBackground()
    }

    /**
     * Background operation is off and nothing is visible: un-REGISTER so the server stops
     * routing calls to a phone that can't ring, and stop the foreground service. The account
     * settings stay; registration resumes the next time the app opens.
     */
    private fun pauseForBackground() {
        if (core == null || activeCall != null) return
        val account = core?.defaultAccount
        if (account != null && account.params.isRegisterEnabled) {
            unregister()
            pausedForBackground = true
        }
        appContext?.let { SipCallService.syncWithSettings(it) }
    }

    fun setBackgroundOperation(enabled: Boolean) {
        AppPreferences.setBackgroundOperation(enabled)
        appContext?.let { SipCallService.syncWithSettings(it) }
    }

    /** Called after the user grants BLUETOOTH_CONNECT, so Linphone can see headsets that are already paired. */
    fun onBluetoothPermissionGranted() = requestSoundDeviceReload(100)

    // ------------------------------------------------------------------ network

    private var lastNetwork: android.net.Network? = null

    /**
     * Linphone already tracks reachability on Android; this only nudges a re-REGISTER when the
     * phone moves to a different network (Wi-Fi <-> mobile) and registration isn't healthy.
     */
    private fun registerNetworkCallback(ctx: Context) {
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java) ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    val changed = lastNetwork != null && lastNetwork != network
                    lastNetwork = network
                    if (!changed) return
                    mainHandler.post {
                        val c = core ?: return@post
                        val acc = c.defaultAccount ?: return@post
                        if (acc.params.isRegisterEnabled && _state.value.registration != RegistrationUiState.Registered) {
                            c.refreshRegisters()
                        }
                    }
                }
            })
        }
    }

    // ------------------------------------------------------------------ calls

    fun call(rawTarget: String) {
        val c = core
        if (c == null) {
            postMessage("SIP engine is not started")
            return
        }
        if (activeCall != null || pendingDial != null) return
        val uri = buildTargetUri(rawTarget)
        if (uri == null) {
            postMessage("Enter a number or SIP address, and set up your account first")
            return
        }
        retryUsed = false
        userHungUp = false
        val account = c.defaultAccount
        // v3.4.2 fix: the first call after the app was idle often failed because it left before the
        // account had re-registered (stale NAT binding / expired registration). Now the call screen
        // opens at once and the INVITE waits (up to 6 s) for the registration to come back.
        if (!rawTarget.contains('@') && _state.value.registration != RegistrationUiState.Registered &&
            account != null
        ) {
            pendingDial = rawTarget
            if (account.params.isRegisterEnabled) runCatching { c.refreshRegisters() } else reconnect()
            showPendingCall(rawTarget)
            mainHandler.removeCallbacks(pendingDialTimeout)
            mainHandler.postDelayed(pendingDialTimeout, 6000)
            return
        }
        placeCall(rawTarget)
    }

    private var pendingDial: String? = null
    private var retryUsed = false
    private var userHungUp = false
    private var reachedRemote = false
    private var callStartedAt = 0L
    private var lastTarget: String? = null
    /** A failed first attempt that is being retried: its late End/Released events are ignored. */
    private var abandonedCall: Call? = null
    private val pendingDialTimeout = Runnable { firePendingDial() }

    private fun firePendingDial() {
        val t = pendingDial ?: return
        pendingDial = null
        mainHandler.removeCallbacks(pendingDialTimeout)
        if (userHungUp) return
        placeCall(t)
    }

    /** Shows the outgoing call screen while the INVITE waits for registration. */
    private fun showPendingCall(target: String) {
        appContext?.let { SipCallService.ensureRunning(it) }
        _state.update {
            it.copy(
                callState = CallUiState.Outgoing, remoteParty = target, remoteNumber = target,
                isIncoming = false, isMuted = false, isSpeakerOn = false, isOnHold = false, isRecording = false,
                otherParty = "", otherNumber = "", otherState = null, inConference = false
            )
        }
    }

    private fun cancelPendingDial() {
        pendingDial = null
        mainHandler.removeCallbacks(pendingDialTimeout)
        _state.update { it.copy(callState = CallUiState.Idle, remoteParty = "", remoteNumber = "") }
        refreshCallHistory()
        appContext?.let { SipCallService.onCallFinished(it) }
        if (!appVisible && !AppPreferences.settings.value.backgroundOperation) pauseForBackground()
    }

    private fun placeCall(rawTarget: String) {
        val c = core ?: return
        if (activeCall != null) return
        val uri = buildTargetUri(rawTarget) ?: run { cancelPendingDial(); return }
        lastTarget = rawTarget
        reachedRemote = false
        callStartedAt = System.currentTimeMillis()
        val address = Factory.instance().createAddress(uri)
        if (address == null) {
            postMessage("Invalid address: $rawTarget")
            cancelPendingDial()
            return
        }
        val params = c.createCallParams(null)
        if (params == null) {
            postMessage("Could not create call")
            cancelPendingDial()
            return
        }
        val path = newRecordingPath(address.username ?: rawTarget)
        params.setRecordFile(path)
        currentRecordingPath = path
        val call = c.inviteAddressWithParams(address, params)
        if (call == null) {
            postMessage("Call failed to start")
            cancelPendingDial()
            return
        }
        beginCall(call, incoming = false)
    }

    fun acceptCall() {
        val c = core ?: return
        val call = activeCall ?: return
        if (call.state != Call.State.IncomingReceived && call.state != Call.State.IncomingEarlyMedia) return
        val params = c.createCallParams(call) ?: return
        val path = newRecordingPath(call.remoteAddress.username ?: "incoming")
        params.setRecordFile(path)
        currentRecordingPath = path
        call.acceptWithParams(params)
    }

    /** Hangs up an active call or declines an incoming one. */
    fun hangUp() {
        userHungUp = true
        if (pendingDial != null && activeCall == null) { cancelPendingDial(); return }
        val call = activeCall
        if (call == null) {
            if (abandonedCall != null) { abandonedCall = null; cancelPendingDial() }
            core?.terminateAllCalls()
            return
        }
        if (_state.value.inConference) {
            // Ends the local conference and every call in it.
            val c = core
            if (c == null || runCatching { c.terminateConference() }.getOrDefault(-1) != 0) c?.terminateAllCalls()
            return
        }
        if (_state.value.callState == CallUiState.Incoming) call.decline(Reason.Declined) else call.terminate()
    }

    fun toggleMute() {
        val c = core ?: return
        val muted = !_state.value.isMuted
        c.isMicEnabled = !muted
        _state.update { it.copy(isMuted = muted) }
    }

    /** Speaker button: switches between the speaker and the last non-speaker route. */
    fun toggleSpeaker() {
        if (_state.value.audioRoute == AudioRoute.Speaker) {
            val back = lastNonSpeakerRoute.takeIf { r -> availableRoutes().any { it.route == r } } ?: bestPrivateRoute()
            selectAudioRoute(back)
        } else {
            selectAudioRoute(AudioRoute.Speaker)
        }
    }

    // ------------------------------------------------------------------ audio routing
    //
    // Routing is done only through Linphone's AudioDevice API (call.outputAudioDevice /
    // inputAudioDevice). For a Bluetooth device Linphone itself starts Bluetooth SCO (API < 31)
    // or calls AudioManager.setCommunicationDevice() (API 31+), requests call audio focus and puts
    // the AudioManager in communication mode, so the app never drives AudioManager directly and
    // the two can't fight over the route.

    private var lastNonSpeakerRoute: AudioRoute = AudioRoute.Earpiece
    private var knownRoutes: Set<AudioRoute> = emptySet()
    private var routeApplied = false
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val reloadDevices = Runnable { runCatching { core?.reloadSoundDevices() } }

    private fun routeOf(d: AudioDevice): AudioRoute? = when (d.type) {
        AudioDevice.Type.Earpiece -> AudioRoute.Earpiece
        AudioDevice.Type.Speaker -> AudioRoute.Speaker
        AudioDevice.Type.Bluetooth, AudioDevice.Type.HearingAid -> AudioRoute.Bluetooth
        AudioDevice.Type.Headset, AudioDevice.Type.Headphones, AudioDevice.Type.GenericUsb -> AudioRoute.Wired
        else -> null // BluetoothA2DP (music only), Telephony, AuxLine, Microphone…
    }

    /** Output routes that can really carry call audio right now, in a stable order. */
    fun availableRoutes(): List<AudioRouteOption> {
        val c = core ?: return emptyList()
        val byRoute = LinkedHashMap<AudioRoute, AudioRouteOption>()
        c.audioDevices.filter { it.hasCapability(AudioDevice.Capabilities.CapabilityPlay) }.forEach { d ->
            val r = routeOf(d) ?: return@forEach
            if (r !in byRoute) {
                val name = if (r == AudioRoute.Bluetooth || r == AudioRoute.Wired) d.deviceName.ifBlank { r.label } else r.label
                byRoute[r] = AudioRouteOption(r, name)
            }
        }
        return AudioRoute.entries.mapNotNull { byRoute[it] }
    }

    private fun bestPrivateRoute(): AudioRoute {
        val av = availableRoutes().map { it.route }
        return when {
            AudioRoute.Bluetooth in av -> AudioRoute.Bluetooth
            AudioRoute.Wired in av -> AudioRoute.Wired
            AudioRoute.Earpiece in av -> AudioRoute.Earpiece
            else -> AudioRoute.Speaker
        }
    }

    /** Fallback after the current device disappears: wired, then earpiece, then speaker. */
    private fun fallbackRoute(): AudioRoute {
        val av = availableRoutes().map { it.route }
        return when {
            AudioRoute.Wired in av -> AudioRoute.Wired
            AudioRoute.Earpiece in av -> AudioRoute.Earpiece
            else -> AudioRoute.Speaker
        }
    }

    /** Routes the active call (both speaker and microphone side) to [route]. */
    fun selectAudioRoute(route: AudioRoute) {
        val c = core ?: return
        val devices = c.audioDevices
        val output = devices.firstOrNull { routeOf(it) == route && it.hasCapability(AudioDevice.Capabilities.CapabilityPlay) }
        if (output == null) {
            postMessage("${route.label} is not available")
            return
        }
        // Bluetooth and wired headsets use their own microphone; earpiece and speaker use the phone's.
        val input = when (route) {
            AudioRoute.Bluetooth, AudioRoute.Wired ->
                devices.firstOrNull { it.id == output.id && it.hasCapability(AudioDevice.Capabilities.CapabilityRecord) }
                    ?: devices.firstOrNull { routeOf(it) == route && it.hasCapability(AudioDevice.Capabilities.CapabilityRecord) }
            else -> null
        } ?: devices.firstOrNull { it.type == AudioDevice.Type.Microphone && it.hasCapability(AudioDevice.Capabilities.CapabilityRecord) }

        val call = activeCall
        runCatching {
            if (call != null) {
                call.outputAudioDevice = output
                if (input != null) call.inputAudioDevice = input
            } else {
                c.outputAudioDevice = output
                if (input != null) c.inputAudioDevice = input
            }
        }.onFailure { Log.w(TAG, "Audio route change failed", it); postMessage("Could not switch audio"); return }
        if (route != AudioRoute.Speaker) lastNonSpeakerRoute = route
        _state.update { it.copy(audioRoute = route, isSpeakerOn = route == AudioRoute.Speaker, audioRoutes = availableRoutes()) }
    }

    /** Called when Linphone's device list changes (headset plugged, Bluetooth connected or lost). */
    private fun onAudioDevicesChanged() {
        val routes = availableRoutes()
        val now = routes.map { it.route }.toSet()
        val added = now - knownRoutes
        knownRoutes = now
        _state.update { it.copy(audioRoutes = routes) }
        if (activeCall == null) return
        val current = _state.value.audioRoute
        when {
            // A headset connected during the call: move to it, as the system dialer does.
            AudioRoute.Bluetooth in added -> selectAudioRoute(AudioRoute.Bluetooth)
            AudioRoute.Wired in added -> selectAudioRoute(AudioRoute.Wired)
            // The device in use disappeared: never leave the call without a route.
            current !in now -> selectAudioRoute(fallbackRoute())
            else -> syncRouteFromCore()
        }
    }

    /** Reflects a route change made by Linphone itself (e.g. its own fallback) in the UI. */
    private fun syncRouteFromCore() {
        val call = activeCall ?: return
        val dev = runCatching { call.outputAudioDevice }.getOrNull() ?: return
        val r = routeOf(dev) ?: return
        if (r != AudioRoute.Speaker) lastNonSpeakerRoute = r
        _state.update { it.copy(audioRoute = r, isSpeakerOn = r == AudioRoute.Speaker, audioRoutes = availableRoutes()) }
    }

    /**
     * Safety net for Android's own device callbacks: asks Linphone to re-scan its sound devices
     * (debounced). Linphone's broadcast receivers miss Bluetooth headsets when BLUETOOTH_CONNECT
     * was granted after the core started.
     */
    fun requestSoundDeviceReload(delayMs: Long = 600) {
        mainHandler.removeCallbacks(reloadDevices)
        mainHandler.postDelayed(reloadDevices, delayMs)
    }

    private val androidDeviceCallback = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) = requestSoundDeviceReload()
        override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) = requestSoundDeviceReload()
    }

    /** Chooses the call's first route: a connected headset if there is one, otherwise the earpiece. */
    private fun applyInitialRoute() {
        routeApplied = true
        selectAudioRoute(bestPrivateRoute())
    }

    fun toggleHold() {
        val call = activeCall ?: return
        if (_state.value.isOnHold) call.resume() else call.pause()
    }

    fun sendDtmf(digit: Char) {
        val call = activeCall ?: return
        if (_state.value.callState == CallUiState.Connected) call.sendDtmf(digit)
    }

    /** Seconds since the call was answered (0 before it connects). */
    fun currentCallDuration(): Int = activeCall?.duration ?: 0

    /** Manual recording (REC button). Auto record may already have started it. The call screen always shows a REC badge while it runs. */
    fun toggleRecording() {
        val call = activeCall ?: return
        if (_state.value.inConference || otherCall != null) { postMessage("Recording works on a single call"); return }
        if (_state.value.callState != CallUiState.Connected && _state.value.callState != CallUiState.OnHold) {
            postMessage("Recording starts once the call is connected")
            return
        }
        if (call.isRecording) {
            call.stopRecording()
            _state.update { it.copy(isRecording = false) }
            reportRecordingResult()
        } else {
            recordingHandled = true
            val ok = runCatching { call.startRecording() }.isSuccess && call.isRecording
            _state.update { it.copy(isRecording = ok) }
            if (!ok) postMessage("Could not start recording")
        }
    }

    private fun reportRecordingResult() {
        val path = currentRecordingPath ?: return
        val f = File(path)
        if (f.isFile && f.length() > 0) postMessage("Recording saved") else postMessage("Recording could not be saved")
        refreshRecordings()
    }

    // ------------------------------------------------------------------ call state machine

    private fun beginCall(call: Call, incoming: Boolean) {
        activeCall = call
        otherCall = null
        recordingHandled = false
        startQualityUpdates()
        if (incoming) startCustomRing()
        routeApplied = false
        core?.isMicEnabled = true
        appContext?.let { SipCallService.ensureRunning(it) }
        val number = call.remoteAddress.username ?: call.remoteAddress.asStringUriOnly()
        _state.update {
            it.copy(
                callState = if (incoming) CallUiState.Incoming else CallUiState.Outgoing,
                remoteParty = displayNameOf(call),
                remoteNumber = number,
                isIncoming = incoming,
                isMuted = false,
                isSpeakerOn = false,
                isOnHold = false,
                isRecording = false,
                audioRoute = bestPrivateRoute(),
                audioRoutes = availableRoutes(),
                otherParty = "", otherNumber = "", otherState = null, inConference = false
            )
        }
        // Outgoing calls get their route right away so ringback already plays on the headset.
        if (!incoming) applyInitialRoute()
    }

    private fun setCallState(s: CallUiState, onHold: Boolean = false) =
        _state.update { it.copy(callState = s, isOnHold = onHold) }

    private fun uiStateOf(st: Call.State): CallUiState? = when (st) {
        Call.State.IncomingReceived, Call.State.IncomingEarlyMedia -> CallUiState.Incoming
        Call.State.OutgoingInit, Call.State.OutgoingProgress -> CallUiState.Outgoing
        Call.State.OutgoingRinging, Call.State.OutgoingEarlyMedia -> CallUiState.Ringing
        Call.State.Connected, Call.State.StreamsRunning, Call.State.Resuming, Call.State.Updating,
        Call.State.UpdatedByRemote -> CallUiState.Connected
        Call.State.Pausing, Call.State.Paused, Call.State.PausedByRemote -> CallUiState.OnHold
        else -> null
    }

    private fun handleCallState(core: Core, call: Call, st: Call.State) {
        if (call === abandonedCall) {
            if (st == Call.State.Released) abandonedCall = null
            return
        }
        if (call === activeCall && st in setOf(
                Call.State.OutgoingRinging, Call.State.OutgoingEarlyMedia, Call.State.Connected, Call.State.StreamsRunning
            )
        ) reachedRemote = true
        if (st != Call.State.IncomingReceived && st != Call.State.IncomingEarlyMedia && call === activeCall) stopCustomRing()
        // ---- the second (background) call
        if (call === otherCall) {
            when (st) {
                Call.State.End, Call.State.Error, Call.State.Released -> {
                    otherCall = null
                    _state.update { it.copy(otherParty = "", otherNumber = "", otherState = null, inConference = false) }
                    // Back to one call: make sure it isn't left on hold by the swap.
                    activeCall?.let { a -> if (a.state == Call.State.Paused) runCatching { a.resume() } }
                }
                else -> uiStateOf(st)?.let { u -> _state.update { it.copy(otherState = u) } }
            }
            return
        }
        when (st) {
            Call.State.IncomingReceived, Call.State.IncomingEarlyMedia -> {
                if (activeCall != null && activeCall !== call) {
                    call.decline(Reason.Busy)
                } else if (activeCall == null) {
                    val number = call.remoteAddress.username.orEmpty()
                    val reason = com.example.sipdialer.data.blocking.CallBlocker.reasonToBlock(number)
                    if (reason != null) {
                        // Blocked / spam: rejected before it rings, and listed in Call blocking.
                        runCatching { call.decline(Reason.Busy) }
                        com.example.sipdialer.data.blocking.CallBlocker.recordBlocked(number, reason)
                        return
                    }
                    beginCall(call, incoming = true)
                }
            }
            Call.State.OutgoingInit -> if (activeCall == null) beginCall(call, incoming = false)
            Call.State.OutgoingProgress -> if (call === activeCall) setCallState(CallUiState.Outgoing)
            Call.State.OutgoingRinging, Call.State.OutgoingEarlyMedia -> if (call === activeCall) setCallState(CallUiState.Ringing)
            Call.State.Connected -> if (call === activeCall) setCallState(CallUiState.Connected)
            Call.State.StreamsRunning -> if (call === activeCall) {
                setCallState(CallUiState.Connected)
                if (!routeApplied) applyInitialRoute()
                // Auto record (Settings › Call recording, off by default): starts once per call, when the
                // audio first flows. Stopping it by hand, or hold/resume, never restarts it.
                if (com.example.sipdialer.data.preferences.AppPreferences.settings.value.autoRecord &&
                    !recordingHandled && !call.isRecording && otherCall == null && !_state.value.inConference
                ) {
                    recordingHandled = true
                    val ok = runCatching { call.startRecording() }.isSuccess && call.isRecording
                    if (!ok) postMessage("Could not start auto recording")
                }
                _state.update { it.copy(isRecording = call.isRecording) }
            }
            Call.State.Pausing, Call.State.Paused, Call.State.PausedByRemote -> if (call === activeCall) setCallState(CallUiState.OnHold, onHold = st != Call.State.PausedByRemote)
            Call.State.Resuming -> if (call === activeCall) setCallState(CallUiState.Connected)
            Call.State.End, Call.State.Error, Call.State.Released -> {
                if (call === activeCall) {
                    if (shouldRetry(call)) { retryCall(core, call); return }
                    rememberCallError(call)
                    val other = otherCall
                    if (other != null) promoteOtherCall(other) else finishCall(call)
                } else if (activeCall == null && core.callsNb == 0) finishCall(call)
            }
            else -> Unit
        }
    }

    /**
     * An outgoing call that died before the far end ever answered, because the request got no
     * answer (timeout, transport error, 408/503), is retried once on a fresh registration. This is
     * the "first call doesn't go through, the second one does" case.
     */
    private fun shouldRetry(call: Call): Boolean {
        if (retryUsed || userHungUp || reachedRemote || otherCall != null) return false
        if (call.dir != Call.Dir.Outgoing || lastTarget == null) return false
        if (System.currentTimeMillis() - callStartedAt > 35_000) return false
        val ei = runCatching { call.errorInfo }.getOrNull() ?: return false
        val code = ei.protocolCode
        val reason = ei.reason
        return code == 408 || code == 503 || (code == 0 && reason in setOf(
            Reason.IOError, Reason.NoResponse, Reason.ServerTimeout, Reason.Unknown
        ))
    }

    private fun retryCall(core: Core, failed: Call) {
        retryUsed = true
        abandonedCall = failed
        activeCall = null
        stopQualityUpdates()
        val target = lastTarget ?: return
        pendingDial = target
        runCatching { core.refreshRegisters() }
        mainHandler.removeCallbacks(pendingDialTimeout)
        // Registration OK fires it sooner; otherwise go after 2.5 s.
        mainHandler.postDelayed(pendingDialTimeout, 2500)
    }

    private fun rememberCallError(call: Call) {
        val ei = runCatching { call.errorInfo }.getOrNull() ?: return
        val code = ei.protocolCode
        val reason = ei.reason
        if (code >= 300 || (reason != null && reason != Reason.None && reason != Reason.Declined)) {
            val phrase = ei.phrase?.takeIf { it.isNotBlank() } ?: reason?.name.orEmpty()
            val time = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            _state.update { it.copy(lastCallError = "SIP ${if (code > 0) code else "-"} $phrase ($time)".trim()) }
        }
    }

    /** The focused call ended while another exists: that one becomes the call on screen. */
    private fun promoteOtherCall(other: Call) {
        activeCall = other
        otherCall = null
        val st = uiStateOf(other.state) ?: CallUiState.Connected
        _state.update {
            it.copy(
                callState = st, isOnHold = st == CallUiState.OnHold,
                remoteParty = displayNameOf(other),
                remoteNumber = other.remoteAddress.username ?: other.remoteAddress.asStringUriOnly(),
                otherParty = "", otherNumber = "", otherState = null, inConference = false, isRecording = false
            )
        }
        if (other.state == Call.State.Paused) runCatching { other.resume() }
    }

    // ------------------------------------------------------------------ transfer & conference

    /** Puts the current call on hold and dials [rawTarget] as a second call. */
    fun addCall(rawTarget: String) {
        val c = core ?: return
        val current = activeCall ?: return
        if (otherCall != null) { postMessage("Two calls are already in progress"); return }
        if (_state.value.callState != CallUiState.Connected && _state.value.callState != CallUiState.OnHold) {
            postMessage("Wait until the call is connected"); return
        }
        val uri = buildTargetUri(rawTarget) ?: run { postMessage("Enter a valid number"); return }
        val address = Factory.instance().createAddress(uri) ?: run { postMessage("Invalid address: $rawTarget"); return }
        if (current.isRecording) { runCatching { current.stopRecording() }; _state.update { it.copy(isRecording = false) }; reportRecordingResult() }
        val params = c.createCallParams(null) ?: return
        // Swap roles first: callbacks for the held call arrive later on this thread.
        otherCall = current
        if (current.state != Call.State.Paused) runCatching { current.pause() }
        val newCall = c.inviteAddressWithParams(address, params)
        if (newCall == null) {
            otherCall = null
            runCatching { current.resume() }
            postMessage("Call failed to start"); return
        }
        activeCall = newCall
        _state.update {
            it.copy(
                callState = CallUiState.Outgoing, isOnHold = false,
                remoteParty = displayNameOf(newCall),
                remoteNumber = newCall.remoteAddress.username ?: rawTarget,
                otherParty = displayNameOf(current),
                otherNumber = current.remoteAddress.username ?: "",
                otherState = CallUiState.OnHold,
                isRecording = false
            )
        }
    }

    /** Switches which of the two calls is active (the other is put on hold). */
    fun swapCalls() {
        val a = activeCall ?: return
        val b = otherCall ?: return
        if (_state.value.inConference) return
        runCatching { if (a.state != Call.State.Paused) a.pause() }
        runCatching { b.resume() }
        activeCall = b; otherCall = a
        _state.update {
            it.copy(
                callState = CallUiState.Connected, isOnHold = false,
                remoteParty = displayNameOf(b), remoteNumber = b.remoteAddress.username ?: "",
                otherParty = displayNameOf(a), otherNumber = a.remoteAddress.username ?: "", otherState = CallUiState.OnHold
            )
        }
    }

    /** Merges both calls into a local three-way conference hosted on this phone. */
    fun mergeCalls() {
        val c = core ?: return
        val a = activeCall ?: return
        val b = otherCall ?: run { postMessage("Add a call first, then merge"); return }
        val ok = runCatching {
            val conf = c.conference ?: run {
                val params = c.createConferenceParams(null)
                params.isVideoEnabled = false
                params.isLocalParticipantEnabled = true
                c.createConferenceWithParams(params)
            }
            conf != null && conf.addParticipants(arrayOf(a, b)) == 0
        }.getOrDefault(false) || runCatching { c.addAllToConference() == 0 }.getOrDefault(false)
        if (!ok) { postMessage("Could not merge the calls"); return }
        _state.update {
            it.copy(inConference = true, isOnHold = false, callState = CallUiState.Connected, otherState = CallUiState.Connected)
        }
    }

    /** Blind transfer of the current call to [rawTarget] (SIP REFER). */
    fun transferTo(rawTarget: String) {
        val call = activeCall ?: return
        val uri = buildTargetUri(rawTarget) ?: run { postMessage("Enter a valid number"); return }
        val address = Factory.instance().createAddress(uri) ?: run { postMessage("Invalid address: $rawTarget"); return }
        val r = runCatching { call.transferTo(address) }.getOrDefault(-1)
        postMessage(if (r == 0) "Transferring…" else "Transfer failed")
    }

    /** Attended transfer: connects the held party with the current one, then this phone leaves. */
    fun transferAttended() {
        val a = activeCall ?: return
        val b = otherCall ?: return
        val r = runCatching { b.transferToAnother(a) }.getOrDefault(-1)
        postMessage(if (r == 0) "Transferring…" else "Transfer failed")
    }

    // ------------------------------------------------------------------ live call quality

    private val _quality = MutableStateFlow<CallQuality?>(null)
    /** Updated about once a second during a call; null = no data (neutral display). */
    val callQuality: StateFlow<CallQuality?> = _quality.asStateFlow()

    private val qualityTick = object : Runnable {
        override fun run() {
            updateQuality()
            if (activeCall != null) mainHandler.postDelayed(this, 1000)
        }
    }

    private fun startQualityUpdates() {
        mainHandler.removeCallbacks(qualityTick)
        _quality.value = null
        // Show the phone's network signal at once, before the call connects.
        updateQuality()
        mainHandler.postDelayed(qualityTick, 1000)
    }

    /**
     * Signal of the phone's own connection (0..4) for the time before the call's audio runs:
     * Wi-Fi strength from the network, mobile strength from the SIM. Null when Android doesn't say.
     */
    private fun networkBars(): Int? {
        val ctx = appContext ?: return null
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java) ?: return null
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return 0
        if (!caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) return 0
        if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) {
            val rssi = if (android.os.Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
            val r = if (rssi != Int.MIN_VALUE && rssi < 0) rssi else runCatching {
                @Suppress("DEPRECATION")
                ctx.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)?.connectionInfo?.rssi
            }.getOrNull() ?: return null
            return when { r >= -55 -> 4; r >= -66 -> 3; r >= -77 -> 2; r >= -88 -> 1; else -> 0 }
        }
        if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) && android.os.Build.VERSION.SDK_INT >= 28) {
            val level = runCatching {
                ctx.getSystemService(android.telephony.TelephonyManager::class.java)?.signalStrength?.level
            }.getOrNull()
            if (level != null) return level.coerceIn(0, 4)
        }
        if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)) return 4
        return null
    }

    private fun stopQualityUpdates() {
        mainHandler.removeCallbacks(qualityTick)
        _quality.value = null
    }

    fun hasNetwork(): Boolean {
        val cm = appContext?.getSystemService(android.net.ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun networkType(): String {
        val cm = appContext?.getSystemService(android.net.ConnectivityManager::class.java) ?: return "Unknown"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "No connection"
        return when {
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Other"
        }
    }

    private fun updateQuality() {
        val call = activeCall ?: run { _quality.value = null; return }
        val running = call.state == Call.State.StreamsRunning || call.state == Call.State.Updating || call.state == Call.State.UpdatedByRemote
        if (!running) {
            // Calling / ringing: no call audio yet, so show the phone's network signal.
            _quality.value = CallQuality(networkBars(), -1f, -1f, -1f, -1f, -1f, -1f)
            return
        }
        val q = runCatching { call.currentQuality }.getOrDefault(-1f)
        val st = runCatching { call.audioStats }.getOrNull()
        val loss = st?.let { maxOf(it.receiverLossRate, it.localLossRate).coerceAtLeast(0f) } ?: -1f
        val jitter = st?.receiverInterarrivalJitter ?: -1f
        val rttMs = st?.roundTripDelay?.let { if (it > 0f) it * 1000f else -1f } ?: -1f
        val down = st?.downloadBandwidth ?: -1f
        val up = st?.uploadBandwidth ?: -1f
        val haveStats = st != null && (down > 0f || up > 0f)
        var bars: Int? = when {
            !hasNetwork() -> 0
            q >= 0f -> when { q >= 4f -> 4; q >= 3f -> 3; q >= 2f -> 2; q >= 1f -> 1; else -> 0 }
            haveStats -> 4
            else -> null
        }
        if (bars != null && haveStats) {
            if (loss >= 10f) bars = minOf(bars, 1) else if (loss >= 5f) bars = minOf(bars, 2) else if (loss >= 2f) bars = minOf(bars, 3)
            if (rttMs >= 600f) bars = minOf(bars, 2) else if (rttMs >= 300f) bars = minOf(bars, 3)
            if (jitter >= 80f) bars = minOf(bars, 2)
            if (down <= 0f) bars = minOf(bars, 1) // nothing arriving from the other side
        }
        _quality.value = CallQuality(bars, q, loss, jitter, rttMs, down, up)
    }

    fun linphoneVersion(): String = runCatching { core?.version }.getOrNull() ?: "?"

    private fun finishCall(call: Call) {
        if (activeCall == null && _state.value.callState == CallUiState.Idle) return
        val wasRecording = _state.value.isRecording
        if (wasRecording) runCatching { if (call.isRecording) call.stopRecording() }
        activeCall = null
        otherCall = null
        recordingHandled = false
        stopCustomRing()
        stopQualityUpdates()
        core?.isMicEnabled = true
        _state.update {
            it.copy(
                callState = CallUiState.Idle,
                remoteParty = "",
                remoteNumber = "",
                isIncoming = false,
                isMuted = false,
                isSpeakerOn = false,
                isOnHold = false,
                isRecording = false,
                audioRoute = AudioRoute.Earpiece,
                otherParty = "", otherNumber = "", otherState = null, inConference = false
            )
        }
        routeApplied = false
        lastNonSpeakerRoute = AudioRoute.Earpiece
        if (wasRecording) reportRecordingResult()
        currentRecordingPath = null
        refreshCallHistory()
        refreshRecordings()
        // Show the deducted balance once the billing server has processed the call.
        BalanceManager.onCallEnded()
        // Background operation off and app not visible: drop the registration and the service.
        appContext?.let { SipCallService.onCallFinished(it) }
        if (!appVisible && !AppPreferences.settings.value.backgroundOperation) pauseForBackground()
    }

    private fun displayNameOf(call: Call): String {
        val a = call.remoteAddress
        return a.displayName?.takeIf { it.isNotBlank() } ?: a.username ?: a.asStringUriOnly()
    }

    private fun buildTargetUri(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        if (t.startsWith("sip:", ignoreCase = true) || t.startsWith("sips:", ignoreCase = true)) return t
        if (t.contains('@')) return "sip:$t"
        val domain = savedAccount().domain
        if (domain.isBlank()) return null
        val dialable = t.all { it.isDigit() || it in "+*#-() " }
        val user = if (dialable) t.filter { it.isDigit() || it in "+*#" } else t
        return "sip:${user.replace("#", "%23")}@$domain"
    }

    // ------------------------------------------------------------------ history & recordings

    fun refreshCallHistory() {
        val c = core ?: return
        val logs = c.callLogs.take(200)
        val index = HashMap<String, CallLog>()
        val items = logs.mapIndexed { i, log ->
            val addr = log.remoteAddress
            val id = (log.callId?.takeIf { it.isNotBlank() } ?: "log") + "#" + log.startDate + "#" + i
            index[id] = log
            CallHistoryItem(
                id = id,
                number = addr.username ?: PhoneNumbers.userPart(addr.asStringUriOnly()),
                displayName = addr.displayName?.takeIf { it.isNotBlank() },
                uri = addr.asStringUriOnly(),
                direction = if (log.dir == Call.Dir.Outgoing) CallDirection.Outgoing else CallDirection.Incoming,
                missed = log.status == Call.Status.Missed,
                declined = log.status == Call.Status.Declined,
                durationSec = log.duration,
                timestampMs = log.startDate * 1000L
            )
        }
        callLogIndex = index
        _state.update { it.copy(callHistory = items) }
    }

    fun deleteHistory(ids: Collection<String>) {
        val c = core ?: return
        ids.forEach { id -> callLogIndex[id]?.let { runCatching { c.removeCallLog(it) } } }
        refreshCallHistory()
    }

    fun recordingsDir(): File {
        val ctx = requireNotNull(appContext) { "SipManager not initialised" }
        val dir = ctx.getExternalFilesDir("CallRecordings") ?: File(ctx.filesDir, "CallRecordings")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun newRecordingPath(party: String): String {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safe = party.replace(Regex("[^A-Za-z0-9+_.-]"), "_").take(32)
        return File(recordingsDir(), "call_${ts}_$safe.wav").absolutePath
    }

    private fun partyFromName(name: String): String {
        // call_yyyyMMdd_HHmmss_<party>.wav
        val base = name.removeSuffix(".wav").removeSuffix(".mkv")
        val parts = base.split('_', limit = 4)
        return if (parts.size == 4 && parts[0] == "call") parts[3] else base
    }

    /** Lists recordings on a background thread so the UI never waits for storage. */
    fun refreshRecordings() {
        if (appContext == null) return
        io.launch {
            val files = runCatching { recordingsDir().listFiles { f -> f.isFile && f.length() > 0 }.orEmpty() }.getOrDefault(emptyArray())
            val items = files.sortedByDescending { it.lastModified() }
                .map { RecordingItem(it.name, it.absolutePath, partyFromName(it.name), it.lastModified(), it.length()) }
            _state.update { it.copy(recordings = items) }
        }
    }

    fun deleteRecording(path: String) {
        val ok = runCatching { File(path).delete() }.getOrDefault(false)
        if (!ok) Log.w(TAG, "Recording delete failed")
        refreshRecordings()
    }

    // ------------------------------------------------------------------ messages

    fun postMessage(text: String) = _state.update { it.copy(message = text) }

    fun consumeMessage() = _state.update { it.copy(message = null) }
}
