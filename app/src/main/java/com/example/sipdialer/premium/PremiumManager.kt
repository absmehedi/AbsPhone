package com.example.sipdialer.premium

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

enum class PremiumStatus(val label: String) {
    Free("Free"),
    RequestSent("Activation request sent — waiting for code"),
    Active("Premium active (lifetime)")
}

data class PremiumState(
    val status: PremiumStatus = PremiumStatus.Free,
    val deviceId: String = "",
    /** Transaction ID the user last submitted (shown back to them only). */
    val requestTrxId: String = ""
) {
    val isPremium: Boolean get() = status == PremiumStatus.Active
}

/**
 * Lifetime Premium, unlocked offline by an activation code signed by the owner (Ed25519).
 *
 * Premium is never decided by a stored flag: at every start the stored signed code is verified
 * again (signature + this device's ID). Nothing here logs codes or Transaction IDs.
 */
object PremiumManager {
    const val PRICE_TEXT = "499 BDT (one-time)"
    const val BKASH_NUMBER = "01610749306"
    const val REQUEST_EMAIL = "absmehedi.assistant@gmail.com"

    private const val PREFS = "premium_state"
    private const val K_DEVICE = "device_id"
    private const val K_CODE = "activation_code"
    private const val K_USED = "used_trx"
    private const val K_REQ_TRX = "request_trx"
    private const val K_REQ_SENT = "request_sent"

    private var prefs: SharedPreferences? = null
    private val _state = MutableStateFlow(PremiumState())
    val state: StateFlow<PremiumState> = _state.asStateFlow()

    val isPremium: Boolean get() = _state.value.isPremium

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        // Stable per-install ID, kept in app-private storage (survives restarts and updates).
        var id = p.getString(K_DEVICE, null)
        if (id.isNullOrBlank()) {
            id = UUID.randomUUID().toString()
            p.edit().putString(K_DEVICE, id).commit()
        }
        val stored = p.getString(K_CODE, null)
        val active = stored != null && ActivationCodes.check(stored, id) is CodeCheck.Valid
        _state.value = PremiumState(
            status = when {
                active -> PremiumStatus.Active
                p.getBoolean(K_REQ_SENT, false) -> PremiumStatus.RequestSent
                else -> PremiumStatus.Free
            },
            deviceId = id,
            requestTrxId = p.getString(K_REQ_TRX, "").orEmpty()
        )
    }

    fun normalizeTrx(raw: String): String = raw.trim().uppercase(Locale.ROOT)

    /**
     * Opens the email app with the activation request. Returns an English error, or null when the
     * email app was opened (status then becomes "request sent").
     */
    fun sendActivationRequest(context: Context, rawTrx: String, appVersion: String): String? {
        val trx = normalizeTrx(rawTrx)
        if (trx.isEmpty()) return "Please enter the bKash Transaction ID."
        val deviceId = _state.value.deviceId
        val subject = "AbsPhone Premium Activation - $trx"
        val body = "AbsPhone Premium Activation Request\n" +
            "Device ID: $deviceId\n" +
            "Transaction ID: $trx\n" +
            "Amount: 499 BDT\n" +
            "Payment method: bKash Personal\n" +
            "App version: $appVersion"
        val uri = Uri.parse("mailto:$REQUEST_EMAIL?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(REQUEST_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (!opened) return "No email app found. Please install or set up an email app."
        prefs?.edit()?.putString(K_REQ_TRX, trx)?.putBoolean(K_REQ_SENT, true)?.apply()
        if (!isPremium) _state.value = _state.value.copy(status = PremiumStatus.RequestSent, requestTrxId = trx)
        return null
    }

    sealed interface ActivationResult {
        data object Success : ActivationResult
        data class Error(val message: String) : ActivationResult
    }

    fun activate(rawCode: String): ActivationResult {
        val code = rawCode.filterNot { it.isWhitespace() }
        if (code.isEmpty()) return ActivationResult.Error("Please paste the activation code.")
        val deviceId = _state.value.deviceId
        val payload = when (val r = ActivationCodes.check(code, deviceId)) {
            is CodeCheck.Valid -> r.payload
            CodeCheck.OtherDevice -> return ActivationResult.Error("This code was issued for a different device")
            CodeCheck.Invalid -> return ActivationResult.Error("Invalid activation code")
        }
        val p = prefs ?: return ActivationResult.Error("Invalid activation code")
        val used = runCatching { JSONObject(p.getString(K_USED, "{}") ?: "{}") }.getOrDefault(JSONObject())
        val hash = sha256(code)
        val previous = used.optString(payload.trxId, "")
        if (previous.isNotEmpty() && previous != hash) {
            return ActivationResult.Error("This Transaction ID was already used with a different code")
        }
        used.put(payload.trxId, hash)
        val ok = p.edit().putString(K_CODE, code).putString(K_USED, used.toString()).commit()
        if (!ok) return ActivationResult.Error("Could not save the activation. Please try again.")
        _state.value = _state.value.copy(status = PremiumStatus.Active)
        return ActivationResult.Success
    }

    /** The premium support address; decoded only while Premium is active, otherwise null. */
    fun supportEmail(): String? {
        if (!isPremium) return null
        val a = intArrayOf(59, 84, 254, 54, 114, 151, 2, 11, 92, 45, 192, 206, 66, 207, 198)
        val b = intArrayOf(50, 36, 18, 56, 247, 7, 8, 251, 83, 67, 231, 105, 224, 225, 31, 137)
        val k = intArrayOf(0x5A, 0x13, 0xC7, 0x29, 0x8E, 0x41, 0xB2, 0x6D)
        val all = a + b
        val sb = StringBuilder(all.size)
        for (i in all.indices) sb.append((all[i] xor k[i % 8] xor ((i * 37) and 0xff)).toChar())
        return sb.toString()
    }

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
