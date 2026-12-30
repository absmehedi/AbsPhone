package com.example.sipdialer.premium

import java.util.Base64

/** Contents of a signed activation code. */
data class ActivationPayload(
    val v: Int,
    val deviceId: String,
    val trxId: String,
    val plan: String,
    val priceBdt: Int,
    val issuedAt: String
)

sealed interface CodeCheck {
    data class Valid(val payload: ActivationPayload) : CodeCheck
    /** Malformed, unsigned, tampered, wrong key, wrong plan or price. */
    data object Invalid : CodeCheck
    /** Correctly signed, but for another Device ID. */
    data object OtherDevice : CodeCheck
}

/**
 * Offline activation codes: ABS1.<base64url(payload_json)>.<base64url(ed25519_signature)>.
 * The signature covers the exact payload bytes. Only the owner's PUBLIC key is in the app.
 * Pure Kotlin/JVM (no Android classes), so it is unit-tested off-device.
 */
object ActivationCodes {
    const val PREFIX = "ABS1"
    const val PLAN = "lifetime"
    const val PRICE_BDT = 499
    private const val PUBLIC_KEY_B64 = "ubE075vS6tQ8tCuOwguHLpDhoPyoTHNFk+QdQHhu7PI="
    val PUBLIC_KEY: ByteArray = Base64.getDecoder().decode(PUBLIC_KEY_B64)

    fun check(rawCode: String, deviceId: String, publicKey: ByteArray = PUBLIC_KEY): CodeCheck {
        val code = rawCode.filterNot { it.isWhitespace() }
        val parts = code.split('.')
        if (parts.size != 3 || parts[0] != PREFIX || parts[1].isEmpty() || parts[2].isEmpty()) return CodeCheck.Invalid
        val payloadBytes = b64url(parts[1]) ?: return CodeCheck.Invalid
        val sig = b64url(parts[2]) ?: return CodeCheck.Invalid
        if (sig.size != 64) return CodeCheck.Invalid
        if (!Ed25519.verify(publicKey, payloadBytes, sig)) return CodeCheck.Invalid
        val map = FlatJson.parse(String(payloadBytes, Charsets.UTF_8)) ?: return CodeCheck.Invalid
        val p = runCatching {
            ActivationPayload(
                v = (map["v"] as Number).toInt(),
                deviceId = map["device_id"] as String,
                trxId = map["trx_id"] as String,
                plan = map["plan"] as String,
                priceBdt = (map["price_bdt"] as Number).toInt(),
                issuedAt = map["issued_at"] as? String ?: ""
            )
        }.getOrNull() ?: return CodeCheck.Invalid
        if (p.v != 1 || p.plan != PLAN || p.priceBdt != PRICE_BDT || p.trxId.isBlank()) return CodeCheck.Invalid
        if (p.deviceId != deviceId) return CodeCheck.OtherDevice
        return CodeCheck.Valid(p)
    }

    /** Base64url (also accepts standard alphabet), padding optional. */
    fun b64url(s: String): ByteArray? = runCatching {
        val norm = s.replace('+', '-').replace('/', '_').trimEnd('=')
        Base64.getUrlDecoder().decode(norm)
    }.getOrNull()
}

/** Tiny parser for one flat JSON object of strings, numbers, booleans and null. */
internal object FlatJson {
    fun parse(s: String): Map<String, Any?>? = runCatching { Parser(s).obj() }.getOrNull()

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun expect(c: Char) { ws(); require(i < s.length && s[i] == c); i++ }
        fun obj(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            expect('{'); ws()
            if (s[i] == '}') { i++; ws(); require(i == s.length); return out }
            while (true) {
                ws(); val k = str(); expect(':'); ws()
                require(!out.containsKey(k)) // duplicate keys are not accepted
                out[k] = value()
                ws()
                if (s[i] == ',') { i++; continue }
                expect('}'); break
            }
            ws(); require(i == s.length)
            return out
        }
        fun value(): Any? = when {
            s[i] == '"' -> str()
            s.startsWith("true", i) -> { i += 4; true }
            s.startsWith("false", i) -> { i += 5; false }
            s.startsWith("null", i) -> { i += 4; null }
            else -> num()
        }
        fun num(): Number {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(st, i)
            require(t.isNotEmpty())
            return t.toLongOrNull() ?: t.toDouble()
        }
        fun str(): String {
            require(s[i] == '"'); i++
            val sb = StringBuilder()
            while (true) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        when (val e = s[i++]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n')
                            'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> throw IllegalArgumentException("bad escape $e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }
    }
}
