package com.depromeet.team2.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.util.Base64
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

@ConfigurationProperties("app.auth")
class AuthProperties(
    jwtSecretBase64: String,
    val issuer: String,
) {
    val signingKey: SecretKey

    init {
        require(issuer.isNotBlank()) { "JWT issuer must be configured" }
        require(jwtSecretBase64.isNotBlank()) { "AUTH_JWT_SECRET_BASE64 is required" }
        val bytes =
            try {
                Base64.getDecoder().decode(jwtSecretBase64)
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("AUTH_JWT_SECRET_BASE64 must be valid Base64")
            }
        require(bytes.size >= 32) { "AUTH_JWT_SECRET_BASE64 must encode at least 32 bytes" }
        signingKey = SecretKeySpec(bytes, "HmacSHA256")
    }
}
