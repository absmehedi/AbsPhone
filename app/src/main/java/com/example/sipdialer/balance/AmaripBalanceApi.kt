package com.example.sipdialer.balance

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * amarip.net balance API (same flow the panel and the Dial AR app use):
 *   1. POST https://<server>/api/login  {"username": "...", "password": "<website password>"}
 *      -> {"token": "..."} or {"data": {"token": "..."}}
 *   2. GET  https://<server>/api/clients/me   (merchant / reseller: /api/merchant/me)
 *      Authorization: Bearer <token>
 *      -> balance from balance / credit / amount / available_balance / wallet
 *
 * Uses the platform HttpURLConnection, so no extra HTTP library is added to the APK.
 * Blocking: call only from Dispatchers.IO. Credentials are only ever sent over HTTPS to the
 * server the user configured; nothing here logs them.
 */
class AmaripBalanceApi(server: String) {

    data class Balance(
        val amount: Double,
        val currency: String,
        val name: String?,
        val username: String?,
        val endpoint: String
    )

    /** Why a request failed, so the UI can show a precise, friendly message. */
    enum class Failure { WrongPassword, Unauthorized, Network, Server, BadResponse }

    class BalanceException(val failure: Failure, message: String, cause: Throwable? = null) : IOException(message, cause)

    private val base: String = "https://" + server.trim()
        .removePrefix("https://").removePrefix("http://").trimEnd('/')
        .ifBlank { DEFAULT_SERVER }

    /** Step 1: website login. Returns the Bearer token. */
    fun login(username: String, websitePassword: String): String {
        val body = JSONObject().put("username", username).put("password", websitePassword).toString()
        val (code, text) = request("POST", "/api/login", token = null, body = body)
        when {
            code == 401 || code == 422 || code == 400 -> throw BalanceException(Failure.WrongPassword, "Login rejected: HTTP $code")
            code == 403 || code >= 500 -> throw BalanceException(Failure.Server, "Login failed: HTTP $code")
            code !in 200..299 -> throw BalanceException(Failure.Server, "Login failed: HTTP $code")
        }
        val json = parseJson(text)
        val token = json.optString("token").ifBlank { json.optJSONObject("data")?.optString("token").orEmpty() }
        if (token.isBlank()) {
            // Some panels answer 200 with {"success": false} for a wrong password.
            throw BalanceException(Failure.WrongPassword, "Login response has no token")
        }
        return token
    }

    /**
     * Step 2: reads the balance. [preferred] is the endpoint that worked last time for this
     * account; it is tried first so a refresh is normally a single request.
     */
    fun fetchBalance(token: String, preferred: String?): Balance {
        val order = (listOfNotNull(preferred) + ENDPOINTS).distinct()
        var last: BalanceException? = null
        for (endpoint in order) {
            val (code, text) = request("GET", endpoint, token = token, body = null)
            when {
                code == 401 -> throw BalanceException(Failure.Unauthorized, "Token expired")
                code in 200..299 -> {
                    val parsed = runCatching { parseBalance(parseJson(text), endpoint) }.getOrNull()
                    if (parsed != null) return parsed
                    last = BalanceException(Failure.BadResponse, "No balance field at $endpoint")
                }
                code == 404 || code == 403 -> last = BalanceException(if (code == 403) Failure.Server else Failure.BadResponse, "HTTP $code at $endpoint")
                else -> last = BalanceException(Failure.Server, "HTTP $code at $endpoint")
            }
        }
        throw last ?: BalanceException(Failure.BadResponse, "Could not read the balance")
    }

    private fun request(method: String, path: String, token: String?, body: String?): Pair<Int, String> {
        val conn = try {
            (URL(base + path).openConnection() as HttpURLConnection)
        } catch (e: Exception) {
            throw BalanceException(Failure.Network, "Bad server address", e)
        }
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.useCaches = false
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Accept", "application/json")
            if (token != null) {
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.setRequestProperty("Cache-Control", "no-cache")
            }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val text = stream?.use { s -> s.readBytes().toString(Charsets.UTF_8).take(MAX_BODY) }.orEmpty()
            return code to text
        } catch (e: BalanceException) {
            throw e
        } catch (e: UnknownHostException) {
            throw BalanceException(Failure.Network, "Host not found", e)
        } catch (e: SocketTimeoutException) {
            throw BalanceException(Failure.Network, "Timed out", e)
        } catch (e: SSLException) {
            throw BalanceException(Failure.Server, "Secure connection failed", e)
        } catch (e: IOException) {
            throw BalanceException(Failure.Network, "Connection failed", e)
        } finally {
            conn.disconnect()
        }
    }

    private fun parseJson(text: String): JSONObject = try {
        JSONObject(text)
    } catch (e: Exception) {
        throw BalanceException(Failure.BadResponse, "Response is not JSON", e)
    }

    private fun parseBalance(json: JSONObject, endpoint: String): Balance? {
        val data = json.optJSONObject("data")
        val scopes = listOfNotNull(
            json, data,
            json.optJSONObject("client"), json.optJSONObject("merchant"), json.optJSONObject("user"),
            data?.optJSONObject("client"), data?.optJSONObject("merchant"), data?.optJSONObject("user")
        )
        for (scope in scopes) {
            for (field in BALANCE_FIELDS) {
                if (!scope.has(field) || scope.isNull(field)) continue
                val amount = scope.optString(field).replace(",", "").trim().toDoubleOrNull() ?: continue
                return Balance(
                    amount = amount,
                    currency = scope.optString("currency").ifBlank { json.optString("currency") }.ifBlank { "BDT" },
                    name = scope.optString("name").ifBlank { null },
                    username = scope.optString("username").ifBlank { null },
                    endpoint = endpoint
                )
            }
        }
        return null
    }

    companion object {
        const val DEFAULT_SERVER = "amarip.net"
        private val ENDPOINTS = listOf("/api/clients/me", "/api/merchant/me")
        private val BALANCE_FIELDS = listOf("balance", "credit", "amount", "available_balance", "wallet")
        private const val MAX_BODY = 256 * 1024
    }
}
