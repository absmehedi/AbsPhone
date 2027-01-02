package com.example.sipdialer.sip

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.sipdialer.MainActivity
import com.example.sipdialer.data.preferences.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The one foreground service of the app. It runs:
 *  - during every call (ringing, outgoing, connected, on hold), so audio survives the screen
 *    locking or the app being left, and
 *  - while idle only when the user turned on Settings -> Background operation.
 * It also owns the call notifications and the proximity screen-off lock.
 * Android may still stop the process (and a force-stopped app can't receive calls).
 */
class SipCallService : Service() {

    private data class NotifModel(
        val registration: RegistrationUiState,
        val callState: CallUiState,
        val remote: String,
        val muted: Boolean,
        val route: AudioRoute
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null
    private var proximity: ProximityController? = null
    private var currentFgsType = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createChannels()
        proximity = ProximityController(this)
        // Process recreated by Android (START_STICKY): bring the SIP engine back first.
        AppPreferences.init(applicationContext)
        if (!SipManager.isStarted &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { SipManager.init(applicationContext) }
        }
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        // Incoming calls: high importance (heads-up / full screen). The SIP engine rings, so no channel sound.
        // v3.4.2: fresh channel id, so a channel lowered on an older version (no pop-up, no full screen) is replaced.
        runCatching { nm.deleteNotificationChannel("sip_incoming_calls") }
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
                setBypassDnd(false)
                description = "Incoming SIP calls"
                setSound(null, null)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(ONGOING_CHANNEL_ID, "Ongoing calls", NotificationManager.IMPORTANCE_LOW).apply {
                description = "The call in progress"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        // Idle background connection: minimal, never shown on the lock screen.
        nm.createNotificationChannel(
            NotificationChannel(BACKGROUND_CHANNEL_ID, "Background connection", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Shown while Abs Phone stays connected in the background"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DECLINE, ACTION_HANGUP -> SipManager.hangUp()
            ACTION_MUTE -> SipManager.toggleMute()
            ACTION_SPEAKER -> SipManager.toggleSpeaker()
        }

        val model = currentModel()
        if (!shouldRun(model.callState)) {
            // startForegroundService() must always be answered with startForeground(), even when stopping.
            if (currentFgsType == -1) runCatching {
                ServiceCompat.startForeground(this, NOTIF_ID, buildMain(model), foregroundType(withMic = false))
            }
            stopNow()
            return START_NOT_STICKY
        }
        if (!promote(model)) return START_NOT_STICKY

        if (observer == null) {
            val nm = getSystemService(NotificationManager::class.java)
            observer = scope.launch {
                SipManager.state
                    .map { NotifModel(it.registration, it.callState, it.remoteParty.ifBlank { it.remoteNumber }, it.isMuted, it.audioRoute) }
                    .distinctUntilChanged()
                    .collect { m -> render(nm, m) }
            }
        }
        // Restarted by the system only when the user wants background operation.
        return if (AppPreferences.settings.value.backgroundOperation) START_STICKY else START_NOT_STICKY
    }

    /** Starts (or upgrades) the foreground state; the microphone type is added only for calls. */
    private fun promote(m: NotifModel): Boolean {
        val inCall = m.callState != CallUiState.Idle && m.callState != CallUiState.Incoming
        val type = foregroundType(withMic = inCall)
        if (type == currentFgsType) return true
        return try {
            ServiceCompat.startForeground(this, NOTIF_ID, buildMain(m), type)
            currentFgsType = type
            true
        } catch (e: Exception) {
            // e.g. Android 14 refuses the microphone type while the app is in the background.
            Log.w(TAG, "startForeground with type $type failed", e)
            val fallback = foregroundType(withMic = false)
            try {
                ServiceCompat.startForeground(this, NOTIF_ID, buildMain(m), fallback)
                currentFgsType = fallback
                true
            } catch (e2: Exception) {
                Log.e(TAG, "Unable to start foreground service", e2)
                stopNow()
                false
            }
        }
    }

    private fun render(nm: NotificationManager, m: NotifModel) {
        // Proximity screen-off only while the phone is held to the ear (earpiece route).
        val earCall = m.route == AudioRoute.Earpiece && m.callState in setOf(
            CallUiState.Outgoing, CallUiState.Ringing, CallUiState.Connected, CallUiState.OnHold
        )
        proximity?.setActive(earCall)

        if (!shouldRun(m.callState)) {
            stopNow()
            return
        }
        promote(m)
        if (m.callState == CallUiState.Incoming) {
            wakeScreen()
            // Separate alerting notification: updates to the ongoing one would be silent.
            safeNotify(nm, INCOMING_NOTIF_ID, buildIncoming(m), fallback = { buildIncoming(m, callStyle = false) })
        } else {
            nm.cancel(INCOMING_NOTIF_ID)
            releaseWake()
        }
        safeNotify(nm, NOTIF_ID, buildMain(m), fallback = { buildMain(m, callStyle = false) })
    }

    private var wakeLock: android.os.PowerManager.WakeLock? = null

    /**
     * Turns the display on for a ringing call. Some OEM skins only launch the full-screen
     * intent if the screen is already on, so the screen is woken just before it is posted.
     */
    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(android.os.PowerManager::class.java)
            wakeLock = pm.newWakeLock(
                android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "AbsPhone:incoming"
            ).apply { setReferenceCounted(false); acquire(45_000L) }
        }
    }

    private fun releaseWake() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    private fun safeNotify(nm: NotificationManager, id: Int, n: Notification, fallback: () -> Notification) {
        try {
            nm.notify(id, n)
        } catch (e: Exception) {
            Log.w(TAG, "CallStyle notification rejected, using a plain one", e)
            runCatching { nm.notify(id, fallback()) }
        }
    }

    private fun stopNow() {
        proximity?.setActive(false)
        getSystemService(NotificationManager::class.java).cancel(INCOMING_NOTIF_ID)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        currentFgsType = -1
        stopSelf()
    }

    override fun onDestroy() {
        releaseWake()
        isRunning = false
        proximity?.setActive(false)
        proximity = null
        getSystemService(NotificationManager::class.java).cancel(INCOMING_NOTIF_ID)
        scope.cancel()
        super.onDestroy()
    }

    private fun currentModel(): NotifModel {
        val s = SipManager.state.value
        return NotifModel(s.registration, s.callState, s.remoteParty.ifBlank { s.remoteNumber }, s.isMuted, s.audioRoute)
    }

    private fun foregroundType(withMic: Boolean): Int = when {
        Build.VERSION.SDK_INT >= 30 && withMic ->
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        else -> 0
    }

    private fun serviceIntent(action: String, code: Int): PendingIntent = PendingIntent.getService(
        this, code,
        Intent(this, SipCallService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun activityIntent(action: String?, code: Int): PendingIntent = PendingIntent.getActivity(
        this, code,
        Intent(this, MainActivity::class.java).apply {
            if (action != null) this.action = action
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun person(name: String): Person = Person.Builder().setName(name.ifBlank { com.example.sipdialer.ui.i18n.tr("Unknown") }).setImportant(true).build()

    /** The foreground notification: idle connection status, or the call in progress. */
    private fun buildMain(m: NotifModel, callStyle: Boolean = true): Notification {
        val open = activityIntent(MainActivity.ACTION_SHOW_CALL, 0)
        val idle = m.callState == CallUiState.Idle || m.callState == CallUiState.Incoming
        if (idle) {
            val text = when (m.registration) {
                RegistrationUiState.Registered -> com.example.sipdialer.ui.i18n.tr("Connected · ready for calls")
                RegistrationUiState.Registering -> com.example.sipdialer.ui.i18n.tr("Connecting…")
                RegistrationUiState.Failed -> com.example.sipdialer.ui.i18n.tr("Registration failed")
                RegistrationUiState.Unregistered -> com.example.sipdialer.ui.i18n.tr("Not registered")
            }
            return NotificationCompat.Builder(this, BACKGROUND_CHANNEL_ID)
                .setSmallIcon(com.example.sipdialer.R.drawable.ic_stat_phone)
                .setContentTitle("Abs Phone")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .build()
        }

        val status = when (m.callState) {
            CallUiState.Outgoing -> com.example.sipdialer.ui.i18n.tr("Calling…")
            CallUiState.Ringing -> com.example.sipdialer.ui.i18n.tr("Ringing…")
            CallUiState.OnHold -> com.example.sipdialer.ui.i18n.tr("On hold")
            else -> com.example.sipdialer.ui.i18n.tr("Call in progress")
        }
        val b = NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
            .setSmallIcon(com.example.sipdialer.R.drawable.ic_stat_phone)
            .setContentIntent(open)
            .setContentTitle(m.remote)
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (m.callState == CallUiState.Connected) {
            b.setUsesChronometer(true).setWhen(System.currentTimeMillis() - SipManager.currentCallDuration() * 1000L).setShowWhen(true)
        }
        val hangUp = serviceIntent(ACTION_HANGUP, 3)
        b.addAction(0, if (m.muted) com.example.sipdialer.ui.i18n.tr("Unmute") else com.example.sipdialer.ui.i18n.tr("Mute"), serviceIntent(ACTION_MUTE, 4))
        b.addAction(0, if (m.route == AudioRoute.Speaker) com.example.sipdialer.ui.i18n.tr("Speaker off") else com.example.sipdialer.ui.i18n.tr("Speaker"), serviceIntent(ACTION_SPEAKER, 5))
        if (callStyle && Build.VERSION.SDK_INT >= 31) {
            b.setStyle(NotificationCompat.CallStyle.forOngoingCall(person(m.remote), hangUp))
        } else {
            b.addAction(0, com.example.sipdialer.ui.i18n.tr("Hang up"), hangUp)
        }
        return b.build()
    }

    private fun buildIncoming(m: NotifModel, callStyle: Boolean = true): Notification {
        val open = activityIntent(MainActivity.ACTION_SHOW_CALL, 0)
        // Answer opens the call screen directly (a service can't start an activity on Android 10+).
        val answer = activityIntent(MainActivity.ACTION_ANSWER, 2)
        val decline = serviceIntent(ACTION_DECLINE, 1)
        val fullScreen = canUseFullScreen()
        // The full-screen intent opens the lock-screen incoming activity (v3.4.2).
        val ringScreen = PendingIntent.getActivity(
            this, 7,
            Intent(this, com.example.sipdialer.IncomingCallActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.example.sipdialer.R.drawable.ic_stat_phone)
            .setContentIntent(open)
            .setContentTitle(m.remote)
            .setContentText("Incoming call")
            .setOngoing(true)
            .setAutoCancel(false)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (fullScreen) b.setFullScreenIntent(ringScreen, true)
        // CallStyle on a non-foreground notification needs a full-screen intent.
        if (callStyle && fullScreen && Build.VERSION.SDK_INT >= 31) {
            b.setStyle(NotificationCompat.CallStyle.forIncomingCall(person(m.remote), decline, answer))
        } else {
            b.addAction(0, com.example.sipdialer.ui.i18n.tr("Decline"), decline).addAction(0, com.example.sipdialer.ui.i18n.tr("Answer"), answer)
        }
        return b.build()
    }

    private fun canUseFullScreen(): Boolean =
        Build.VERSION.SDK_INT < 34 || getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    companion object {
        private const val TAG = "SipCallService"
        private const val CHANNEL_ID = "sip_incoming_calls_v2"
        private const val ONGOING_CHANNEL_ID = "sip_ongoing"
        private const val BACKGROUND_CHANNEL_ID = "sip_background"
        private const val NOTIF_ID = 4201
        private const val INCOMING_NOTIF_ID = 4202
        private const val ACTION_DECLINE = "com.example.sipdialer.DECLINE"
        private const val ACTION_HANGUP = "com.example.sipdialer.HANGUP"
        private const val ACTION_MUTE = "com.example.sipdialer.MUTE"
        private const val ACTION_SPEAKER = "com.example.sipdialer.SPEAKER"

        @Volatile var isRunning = false
            private set

        private fun shouldRun(callState: CallUiState): Boolean =
            callState != CallUiState.Idle || AppPreferences.settings.value.backgroundOperation

        /** Starts the service if it should run and isn't running yet; never starts a duplicate. */
        fun ensureRunning(context: Context) {
            if (isRunning) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, SipCallService::class.java)) }
                .onFailure { Log.w(TAG, "Could not start the service", it) }
        }

        /** Applies the Background operation setting: start when wanted, stop when idle and not wanted. */
        fun syncWithSettings(context: Context) {
            val want = shouldRun(SipManager.state.value.callState) &&
                (SipManager.appVisible || SipManager.hasActiveCall || isRunning)
            if (want) ensureRunning(context)
            else if (isRunning) runCatching { context.startService(Intent(context, SipCallService::class.java)) }
        }

        /** After a call: the running service re-evaluates and stops itself if it isn't needed. */
        fun onCallFinished(context: Context) {
            if (isRunning) runCatching { context.startService(Intent(context, SipCallService::class.java)) }
        }
    }
}
