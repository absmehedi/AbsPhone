package com.example.sipdialer.balance

import android.content.Context
import android.content.SharedPreferences
import com.example.sipdialer.security.SecureStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/** What the UI shows about the account balance. */
data class BalanceUiState(
    /** True once a website password is saved; without it no balance can be fetched. */
    val configured: Boolean = false,
    val amount: Double? = null,
    val currency: String = "BDT",
    val updatedAtMs: Long = 0L,
    val loading: Boolean = false,
    /** Friendly message for the last failure, or null. */
    val error: String? = null
) {
    val formatted: String?
        get() = amount?.let { (if (currency.equals("BDT", true)) "৳" else "$currency ") + String.format(Locale.US, "%,.2f", it) }
}

/**
 * Keeps the amarip.net balance for the SIP account.
 *
 * - The website password and the Bearer token are stored only encrypted (Android Keystore).
 * - The last known balance is cached, so it shows instantly on app start.
 * - Refreshes happen on demand only (start, after a call, on resume, on tap): no polling.
 * - Only one request runs at a time; identical requests are not duplicated.
 * - An expired token (HTTP 401) triggers exactly one silent re-login and retry.
 * - Failures never throw into the UI and never affect calling.
 */
object BalanceManager {
    private const val PREFS = "balance"
    private const val K_USER = "username"
    private const val K_SERVER = "server"
    private const val K_PASSWORD = "website_password_enc"
    private const val K_TOKEN = "token_enc"
    private const val K_ENDPOINT = "endpoint"
    private const val K_AMOUNT = "amount"
    private const val K_CURRENCY = "currency"
    private const val K_UPDATED = "updated_at"

    /** Automatic refreshes closer together than this are skipped (taps always refresh). */
    private const val MIN_AUTO_INTERVAL_MS = 30_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefs: SharedPreferences? = null
    private var job: Job? = null

    private val _state = MutableStateFlow(BalanceUiState())
    val state: StateFlow<BalanceUiState> = _state.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        val hasPassword = !p.getString(K_PASSWORD, null).isNullOrEmpty()
        val cached = if (p.contains(K_AMOUNT)) p.getString(K_AMOUNT, null)?.toDoubleOrNull() else null
        _state.value = BalanceUiState(
            configured = hasPassword,
            amount = cached,
            currency = p.getString(K_CURRENCY, "BDT") ?: "BDT",
            updatedAtMs = p.getLong(K_UPDATED, 0L)
        )
    }

    fun savedServer(): String = prefs?.getString(K_SERVER, null)?.ifBlank { null } ?: AmaripBalanceApi.DEFAULT_SERVER

    /** Decrypts the saved website password for the account form (empty when none). */
    fun savedWebsitePassword(): String = SecureStore.decrypt(prefs?.getString(K_PASSWORD, null)).orEmpty()

    /**
     * Saves the balance login. The amarip username is the SIP username. Changing the user, the
     * password or the server drops the cached token and balance so nothing stale is shown.
     */
    fun saveCredentials(username: String, websitePassword: String, server: String) {
        val p = prefs ?: return
        val srv = server.trim().removePrefix("https://").removePrefix("http://").trimEnd('/').ifBlank { AmaripBalanceApi.DEFAULT_SERVER }
        val changed = p.getString(K_USER, "") != username || p.getString(K_SERVER, AmaripBalanceApi.DEFAULT_SERVER) != srv ||
            savedWebsitePassword() != websitePassword
        if (!changed && _state.value.configured == websitePassword.isNotEmpty()) {
            if (websitePassword.isNotEmpty()) refresh(force = true)
            return
        }

        val e = p.edit().putString(K_USER, username).putString(K_SERVER, srv)
        if (websitePassword.isEmpty()) {
            e.remove(K_PASSWORD)
        } else {
            val enc = SecureStore.encrypt(websitePassword) ?: return
            e.putString(K_PASSWORD, enc)
        }
        if (changed) e.remove(K_TOKEN).remove(K_ENDPOINT).remove(K_AMOUNT).remove(K_UPDATED)
        e.apply()
        _state.value = if (changed) BalanceUiState(configured = websitePassword.isNotEmpty())
        else _state.value.copy(configured = websitePassword.isNotEmpty())
        if (websitePassword.isNotEmpty()) refresh(force = true)
    }

    /** Refresh triggered by the user (tap / pull): always runs. */
    fun refreshNow() = refresh(force = true)

    /** Refresh triggered by the app (start, resume): skipped when the balance is fresh. */
    fun refreshIfStale() = refresh(force = false)

    /** After a call ends, give the billing server a moment to deduct the cost, then refresh. */
    fun onCallEnded() {
        if (!_state.value.configured || !com.example.sipdialer.data.preferences.AppPreferences.settings.value.balanceEnabled) return
        scope.launch {
            delay(2_500)
            refresh(force = true)
        }
    }

    private fun refresh(force: Boolean) {
        val p = prefs ?: return
        val st = _state.value
        if (!st.configured) return
        // The balance is optional: nothing is fetched while it is turned off in Settings.
        if (!com.example.sipdialer.data.preferences.AppPreferences.settings.value.balanceEnabled) return
        if (job?.isActive == true) return // one request at a time
        if (!force && st.error == null && System.currentTimeMillis() - st.updatedAtMs < MIN_AUTO_INTERVAL_MS) return

        job = scope.launch {
            _state.update { it.copy(loading = true) }
            val result = runCatching { fetch(p) }
            result.onSuccess { b ->
                p.edit()
                    .putString(K_AMOUNT, b.amount.toString())
                    .putString(K_CURRENCY, b.currency)
                    .putLong(K_UPDATED, System.currentTimeMillis())
                    .putString(K_ENDPOINT, b.endpoint)
                    .apply()
                _state.update {
                    it.copy(amount = b.amount, currency = b.currency, updatedAtMs = System.currentTimeMillis(), loading = false, error = null)
                }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, error = messageFor(e)) }
            }
        }
    }

    private fun fetch(p: SharedPreferences): AmaripBalanceApi.Balance {
        val user = p.getString(K_USER, "").orEmpty()
        val password = SecureStore.decrypt(p.getString(K_PASSWORD, null)).orEmpty()
        if (user.isBlank() || password.isEmpty()) {
            throw AmaripBalanceApi.BalanceException(AmaripBalanceApi.Failure.WrongPassword, "No credentials")
        }
        val api = AmaripBalanceApi(savedServer())
        val endpoint = p.getString(K_ENDPOINT, null)
        var token = SecureStore.decrypt(p.getString(K_TOKEN, null)).orEmpty()

        fun freshToken(): String = api.login(user, password).also { t ->
            SecureStore.encrypt(t)?.let { p.edit().putString(K_TOKEN, it).apply() }
        }

        if (token.isEmpty()) token = freshToken()
        return try {
            api.fetchBalance(token, endpoint)
        } catch (e: AmaripBalanceApi.BalanceException) {
            if (e.failure != AmaripBalanceApi.Failure.Unauthorized) throw e
            // Token expired: log in again exactly once and retry.
            p.edit().remove(K_TOKEN).apply()
            val retry = freshToken()
            try {
                api.fetchBalance(retry, endpoint)
            } catch (e2: AmaripBalanceApi.BalanceException) {
                if (e2.failure == AmaripBalanceApi.Failure.Unauthorized) {
                    throw AmaripBalanceApi.BalanceException(AmaripBalanceApi.Failure.Server, "Unauthorized after re-login", e2)
                }
                throw e2
            }
        }
    }

    private fun messageFor(e: Throwable): String {
        val failure = (e as? AmaripBalanceApi.BalanceException)?.failure ?: AmaripBalanceApi.Failure.Server
        return when (failure) {
            AmaripBalanceApi.Failure.WrongPassword ->
                "Wrong website password — enter the correct website password for balance"
            AmaripBalanceApi.Failure.Network ->
                "Could not reach amarip.net — check the internet connection and try again"
            AmaripBalanceApi.Failure.Unauthorized, AmaripBalanceApi.Failure.Server, AmaripBalanceApi.Failure.BadResponse ->
                "Server problem — try again later"
        }
    }
}
