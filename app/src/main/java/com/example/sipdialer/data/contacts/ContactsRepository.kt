package com.example.sipdialer.data.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class Contact(
    val id: Long,
    val name: String,
    val photoUri: String?,
    val numbers: List<String>
) {
    val key: String get() = "c:$id"
    val primaryNumber: String get() = numbers.firstOrNull().orEmpty()
}

object PhoneNumbers {
    /** Digits only (plus a leading +), used for comparisons. Never used to build the SIP target. */
    fun digits(raw: String): String = raw.filter { it.isDigit() }

    /** Two numbers match when their last 9 digits are equal (handles +966 / 0 prefixes). */
    fun same(a: String, b: String): Boolean {
        val da = digits(a); val db = digits(b)
        if (da.isEmpty() || db.isEmpty()) return false
        val n = minOf(9, da.length, db.length)
        return da.takeLast(n) == db.takeLast(n) && minOf(da.length, db.length) >= minOf(6, n)
    }

    /** Extracts the user part from "sip:user@host" so call logs show a plain number. */
    fun userPart(uri: String): String = uri.removePrefix("sip:").removePrefix("sips:").substringBefore('@')
}

object ContactsRepository {
    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun refresh(context: Context) {
        if (!hasPermission(context)) {
            _contacts.value = emptyList(); _loaded.value = true; return
        }
        val list = withContext(Dispatchers.IO) { query(context.applicationContext) }
        _contacts.value = list
        _loaded.value = true
    }

    private fun query(context: Context): List<Contact> {
        val byId = LinkedHashMap<Long, Triple<String, String?, MutableList<String>>>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val name = c.getString(1)?.trim().orEmpty()
                    val photo = c.getString(2)
                    val number = c.getString(3)?.trim().orEmpty()
                    if (number.isEmpty()) continue
                    val entry = byId.getOrPut(id) { Triple(name.ifEmpty { number }, photo, mutableListOf()) }
                    if (entry.third.none { PhoneNumbers.digits(it) == PhoneNumbers.digits(number) }) entry.third += number
                }
            }
        }
        return byId.map { (id, t) -> Contact(id, t.first, t.second, t.third.toList()) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    fun findByNumber(number: String): Contact? {
        if (PhoneNumbers.digits(number).length < 6) return null
        return _contacts.value.firstOrNull { c -> c.numbers.any { PhoneNumbers.same(it, number) } }
    }

    /** Contacts whose number contains the typed digits, or whose name contains the text. */
    fun search(query: String, limit: Int = 50): List<Contact> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val qd = PhoneNumbers.digits(q)
        return _contacts.value.filter { c ->
            c.name.contains(q, ignoreCase = true) ||
                (qd.length >= 2 && c.numbers.any { PhoneNumbers.digits(it).contains(qd) })
        }.take(limit)
    }
}
