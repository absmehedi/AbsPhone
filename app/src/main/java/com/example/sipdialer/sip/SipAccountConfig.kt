package com.example.sipdialer.sip

enum class SipTransport(val label: String, val defaultPort: Int) {
    UDP("UDP", 5060),
    TCP("TCP", 5060),
    TLS("TLS", 5061)
}

data class SipAccountConfig(
    val username: String = "",
    val password: String = "",
    val domain: String = "",
    val port: Int = 5060,
    val transport: SipTransport = SipTransport.UDP
) {
    /** Returns a human readable problem, or null when the configuration can be registered. */
    fun validate(): String? = when {
        username.isBlank() -> "Enter the SIP username"
        username.any { it.isWhitespace() || it == '@' } -> "Username must not contain spaces or @"
        domain.isBlank() -> "Enter the SIP domain or server"
        domain.any { it.isWhitespace() || it == '/' || it == '@' } -> "Server must be a host name or IP address"
        port !in 1..65535 -> "Port must be between 1 and 65535"
        else -> null
    }
}
