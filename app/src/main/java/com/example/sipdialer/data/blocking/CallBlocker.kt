package com.example.sipdialer.data.blocking

import android.content.Context
import android.content.SharedPreferences
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.data.contacts.PhoneNumbers
import com.example.sipdialer.premium.PremiumManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class BlockedCall(val number: String, val timeMs: Long, val reason: String)

data class BlockingState(
    val numbers: List<String> = emptyList(),
    /** Number prefixes treated as spam, e.g. "+88096" or "140". */
    val prefixes: List<String> = emptyList(),
    val blockHidden: Boolean = false,
    val blockUnknown: Boolean = false,
    val recent: List<BlockedCall> = emptyList()
)

/**
 * Premium call blocking / spam filter. Incoming calls that match are declined before the phone
 * rings. Rules only apply while Premium is active.
 */
object CallBlocker {
    private const val PREFS = "call_blocking"
    private var prefs: SharedPreferences? = null
    private val _state = MutableStateFlow(BlockingState())
    val state: StateFlow<BlockingState> = _state.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _state.value = BlockingState(
            numbers = p.getStringSet("numbers", emptySet()).orEmpty().sorted(),
            prefixes = p.getStringSet("prefixes", emptySet()).orEmpty().sorted(),
            blockHidden = p.getBoolean("hidden", false),
            blockUnknown = p.getBoolean("unknown", false),
            recent = runCatching {
                val a = JSONArray(p.getString("recent", "[]"))
                (0 until a.length()).map { a.getJSONObject(it).let { o -> BlockedCall(o.getString("n"), o.getLong("t"), o.optString("r")) } }
            }.getOrDefault(emptyList())
        )
    }

    private fun save(s: BlockingState) {
        _state.value = s
        val recent = JSONArray().apply { s.recent.forEach { put(JSONObject().put("n", it.number).put("t", it.timeMs).put("r", it.reason)) } }
        prefs?.edit()
            ?.putStringSet("numbers", s.numbers.toSet())
            ?.putStringSet("prefixes", s.prefixes.toSet())
            ?.putBoolean("hidden", s.blockHidden)
            ?.putBoolean("unknown", s.blockUnknown)
            ?.putString("recent", recent.toString())
            ?.apply()
    }

    fun isBlockedNumber(number: String): Boolean = _state.value.numbers.any { PhoneNumbers.same(it, number) || it == number }

    fun block(number: String) {
        val n = number.trim()
        if (n.isEmpty() || isBlockedNumber(n)) return
        save(_state.value.copy(numbers = (_state.value.numbers + n).sorted()))
    }

    fun unblock(number: String) = save(_state.value.copy(numbers = _state.value.numbers.filterNot { it == number || PhoneNumbers.same(it, number) }))
    fun addPrefix(prefix: String) {
        val p = prefix.trim().filter { it.isDigit() || it == '+' }
        if (p.isEmpty() || p in _state.value.prefixes) return
        save(_state.value.copy(prefixes = (_state.value.prefixes + p).sorted()))
    }
    fun removePrefix(prefix: String) = save(_state.value.copy(prefixes = _state.value.prefixes - prefix))
    fun setBlockHidden(b: Boolean) = save(_state.value.copy(blockHidden = b))
    fun setBlockUnknown(b: Boolean) = save(_state.value.copy(blockUnknown = b))
    fun clearRecent() = save(_state.value.copy(recent = emptyList()))

    /** Returns why the call should be blocked, or null to let it ring. */
    fun reasonToBlock(number: String): String? {
        if (!PremiumManager.isPremium) return null
        val s = _state.value
        val n = number.trim()
        val hidden = n.isEmpty() || n.equals("anonymous", true) || n.equals("unknown", true) ||
            n.equals("restricted", true) || n.equals("private", true)
        if (hidden) return if (s.blockHidden) "Hidden number" else null
        if (isBlockedNumber(n)) return "Blocked number"
        val digits = n.filter { it.isDigit() || it == '+' }
        if (s.prefixes.any { p -> digits.startsWith(p) || (p.startsWith("+") && digits.startsWith(p.drop(1))) }) return "Spam filter"
        if (s.blockUnknown && ContactsRepository.loaded.value && ContactsRepository.contacts.value.isNotEmpty() && ContactsRepository.findByNumber(n) == null) return "Not in contacts"
        return null
    }

    fun recordBlocked(number: String, reason: String) {
        val list = (listOf(BlockedCall(number.ifBlank { "Hidden number" }, System.currentTimeMillis(), reason)) + _state.value.recent).take(50)
        save(_state.value.copy(recent = list))
    }

    fun exportJson(): JSONObject = JSONObject()
        .put("numbers", JSONArray(_state.value.numbers))
        .put("prefixes", JSONArray(_state.value.prefixes))
        .put("hidden", _state.value.blockHidden)
        .put("unknown", _state.value.blockUnknown)

    fun importJson(o: JSONObject) {
        fun list(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        save(_state.value.copy(
            numbers = (list("numbers") + _state.value.numbers).distinct().sorted(),
            prefixes = (list("prefixes") + _state.value.prefixes).distinct().sorted(),
            blockHidden = o.optBoolean("hidden", _state.value.blockHidden),
            blockUnknown = o.optBoolean("unknown", _state.value.blockUnknown)
        ))
    }
}
