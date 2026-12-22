package com.depromeet.team2.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.net.URI
import java.security.KeyFactory
import java.security.interfaces.ECPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

@ConfigurationProperties("app.auth.apple")
class AppleProperties(
    val clientId: String,
    val teamId: String,
    val keyId: String,
    privateKey: String,
    tokenEncryptionKey: String,
    val baseUrl: URI,
) {
    val signingKey: ECPrivateKey = parsePrivateKey(privateKey)
    val tokenKey: SecretKey = parseTokenKey(tokenEncryptionKey)

    init {
        require(clientId.isNotBlank()) { "APPLE_CLIENT_ID is required" }
        require(APPLE_ID.matches(teamId)) { "APPLE_TEAM_ID must be a 10-character Apple Team ID" }
        require(APPLE_ID.matches(keyId)) { "APPLE_KEY_ID must be a 10-character Apple Key ID" }
        require(baseUrl.scheme == "https" && baseUrl.host != null) { "Apple base URL must be an HTTPS URL" }
    }

    companion object {
        private val APPLE_ID = Regex("[A-Z0-9]{10}")
        private const val TOKEN_KEY_BYTES = 32

        private fun parseTokenKey(value: String): SecretKey {
            val key = runCatching { Base64.getDecoder().decode(value.trim()) }.getOrNull()
            require(key?.size == TOKEN_KEY_BYTES) { "APPLE_TOKEN_ENCRYPTION_KEY must be a Base64 encoded 32-byte key" }
            return SecretKeySpec(key, "AES")
        }

        private fun parsePrivateKey(value: String): ECPrivateKey {
            val body =
                value
                    .replace("\\n", "\n")
                    .lineSequence()
                    .filterNot { it.startsWith("-----") }
                    .joinToString("")
                    .filterNot(Char::isWhitespace)
            val key =
                runCatching {
                    KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)))
                }.getOrNull()
            return requireNotNull(key as? ECPrivateKey) {
                "APPLE_PRIVATE_KEY must be the Sign in with Apple .p8 key (EC PKCS#8 PEM)"
            }
        }
    }
}
