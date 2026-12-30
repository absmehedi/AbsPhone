package com.example.sipdialer.data.backup

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.sipdialer.data.blocking.CallBlocker
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.sip.CallHistoryItem
import com.example.sipdialer.sip.SipManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Premium: backup / restore (JSON file chosen by the user) and call-history export (CSV / PDF). */
object BackupManager {

    private fun stamp(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date())

    fun suggestedBackupName(): String = "AbsPhone-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"
    fun suggestedHistoryName(ext: String): String = "AbsPhone-call-history-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + "." + ext

    /** Writes the backup. SIP passwords are included only when [includePasswords] (the file is then sensitive). */
    fun export(ctx: Context, uri: Uri, includePasswords: Boolean): Result<Unit> = runCatching {
        val s = AppPreferences.settings.value
        val contacts = ContactsRepository.contacts.value
        val favNumbers = contacts.filter { it.key in s.favorites }.map { it.primaryNumber }
        val root = JSONObject()
            .put("app", "AbsPhone").put("format", 1).put("created", stamp())
            .put("settings", JSONObject(AppPreferences.exportMap()))
            .put("accounts", SipManager.exportAccounts(includePasswords))
            .put("blocking", CallBlocker.exportJson())
            .put("speed_dial", JSONObject().apply { s.speedDial.forEach { (k, v) -> put(k.toString(), v) } })
            .put("favourites", JSONArray(favNumbers))
            .put("contacts", JSONArray().apply {
                contacts.forEach { c -> put(JSONObject().put("name", c.name).put("numbers", JSONArray(c.numbers))) }
            })
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(root.toString(2).toByteArray()) }
    }

    data class RestoreSummary(val accounts: Int, val contacts: Int, val passwordsIncluded: Boolean)

    /** Restores settings, accounts, blocking rules, speed dial and favourites. Contacts are returned for import. */
    fun restore(ctx: Context, uri: Uri): Result<RestoreSummary> = runCatching {
        val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val root = JSONObject(text)
        require(root.optString("app") == "AbsPhone") { "This is not an Abs Phone backup file" }
        root.optJSONObject("settings")?.let { AppPreferences.importMap(it) }
        root.optJSONObject("blocking")?.let { CallBlocker.importJson(it) }
        root.optJSONObject("speed_dial")?.let { sd ->
            sd.keys().forEach { k ->
                val key = k.firstOrNull() ?: return@forEach
                val v = sd.optString(k)
                if (key in '2'..'9' && v.contains('|')) AppPreferences.setSpeedDial(key, v.substringBefore('|'), v.substringAfter('|'))
            }
        }
        root.optJSONArray("favourites")?.let { a ->
            for (i in 0 until a.length()) {
                val c = ContactsRepository.findByNumber(a.optString(i)) ?: continue
                if (c.key !in AppPreferences.settings.value.favorites) AppPreferences.toggleFavorite(c.key)
            }
        }
        val accounts = root.optJSONArray("accounts")
        val withPw = accounts != null && (0 until accounts.length()).any { accounts.optJSONObject(it)?.has("password") == true }
        val n = if (accounts != null) SipManager.importAccounts(accounts) else 0
        val contacts = root.optJSONArray("contacts")?.length() ?: 0
        lastRestoredContacts = root.optJSONArray("contacts")
        SipManager.applyAudioSettings()
        RestoreSummary(n, contacts, withPw)
    }

    private var lastRestoredContacts: JSONArray? = null

    /**
     * Hands the restored contacts to the phone's Contacts app as a vCard file (Abs Phone itself only
     * reads contacts). Returns false when there is nothing to import or no app can open it.
     */
    fun importRestoredContacts(ctx: Context): Boolean {
        val a = lastRestoredContacts ?: return false
        if (a.length() == 0) return false
        val sb = StringBuilder()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val name = o.optString("name").replace("\n", " ")
            sb.append("BEGIN:VCARD\r\nVERSION:3.0\r\nFN:").append(name).append("\r\n")
            val nums = o.optJSONArray("numbers")
            if (nums != null) for (j in 0 until nums.length()) sb.append("TEL;TYPE=CELL:").append(nums.optString(j)).append("\r\n")
            sb.append("END:VCARD\r\n")
        }
        val dir = File(ctx.cacheDir, "export").apply { mkdirs() }
        val f = File(dir, "AbsPhone-contacts.vcf")
        f.writeText(sb.toString())
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "text/x-vcard")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(i) }.isSuccess
    }

    // ---------------------------------------------------------------- call history export

    private fun kind(r: CallHistoryItem) = when {
        r.missed -> "Missed"
        r.declined -> "Declined"
        r.outgoing -> "Outgoing"
        else -> "Incoming"
    }

    private fun nameOf(r: CallHistoryItem): String = ContactsRepository.findByNumber(r.number)?.name ?: r.displayName.orEmpty()

    private fun csvCell(v: String): String = "\"" + v.replace("\"", "\"\"") + "\""

    fun exportHistoryCsv(ctx: Context, uri: Uri, items: List<CallHistoryItem>): Result<Int> = runCatching {
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder("Date,Type,Name,Number,Duration (s)\n")
        items.forEach { r ->
            sb.append(csvCell(df.format(Date(r.timestampMs)))).append(',').append(kind(r)).append(',')
                .append(csvCell(nameOf(r))).append(',').append(csvCell(r.number)).append(',').append(r.durationSec).append('\n')
        }
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(sb.toString().toByteArray()) }
        items.size
    }

    fun exportHistoryPdf(ctx: Context, uri: Uri, items: List<CallHistoryItem>): Result<Int> = runCatching {
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val doc = PdfDocument()
        val w = 595; val h = 842; val margin = 40f; val line = 18f
        val title = Paint().apply { textSize = 18f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val head = Paint().apply { textSize = 10f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val body = Paint().apply { textSize = 10f; isAntiAlias = true }
        val cols = floatArrayOf(margin, margin + 105f, margin + 175f, margin + 330f, margin + 455f)
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
            val c = page!!.canvas
            y = margin + 10f
            if (pageNo == 1) {
                c.drawText("Abs Phone — Call history", margin, y, title); y += 22f
                c.drawText("Exported ${df.format(Date())} · ${items.size} calls", margin, y, body); y += 24f
            }
            listOf("Date", "Type", "Name", "Number", "Duration").forEachIndexed { i, t -> c.drawText(t, cols[i], y, head) }
            y += line
        }
        fun clip(s: String, max: Int) = if (s.length > max) s.take(max - 1) + "…" else s
        newPage()
        items.forEach { r ->
            if (y > h - margin) newPage()
            val c = page!!.canvas
            c.drawText(df.format(Date(r.timestampMs)), cols[0], y, body)
            c.drawText(kind(r), cols[1], y, body)
            c.drawText(clip(nameOf(r), 26), cols[2], y, body)
            c.drawText(clip(r.number, 22), cols[3], y, body)
            c.drawText(if (r.durationSec > 0) "%d:%02d".format(r.durationSec / 60, r.durationSec % 60) else "—", cols[4], y, body)
            y += line
        }
        page?.let { doc.finishPage(it) }
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { doc.writeTo(it) }
        doc.close()
        items.size
    }
}
