package com.depromeet.team2.auth.repository

import com.depromeet.team2.auth.config.AppleProperties
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

@Repository
class AppleCredentialRepository(
    private val jdbc: JdbcClient,
    private val properties: AppleProperties,
) {
    private val random = SecureRandom()

    fun save(
        accountId: Long,
        refreshToken: String,
    ) {
        jdbc
            .sql(
                """
                INSERT INTO apple_refresh_tokens (account_id, refresh_token, created_at, updated_at)
                VALUES (:accountId, :refreshToken, now(), now())
                ON CONFLICT (account_id) DO UPDATE
                SET refresh_token = EXCLUDED.refresh_token, updated_at = EXCLUDED.updated_at
                """,
            ).param("accountId", accountId)
            .param("refreshToken", encrypt(accountId, refreshToken))
            .update()
    }

    fun findRefreshToken(accountId: Long): String? =
        jdbc
            .sql("SELECT refresh_token FROM apple_refresh_tokens WHERE account_id = :accountId")
            .param("accountId", accountId)
            .query(String::class.java)
            .optional()
            .orElse(null)
            ?.let { decrypt(accountId, it) }

    private fun encrypt(
        accountId: Long,
        refreshToken: String,
    ): String {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val encrypted = cipher(Cipher.ENCRYPT_MODE, accountId, iv).doFinal(refreshToken.toByteArray())
        return FORMAT_PREFIX + Base64.getEncoder().encodeToString(iv + encrypted)
    }

    private fun decrypt(
        accountId: Long,
        stored: String,
    ): String {
        check(stored.startsWith(FORMAT_PREFIX)) { "Unsupported Apple refresh token format" }
        val bytes = Base64.getDecoder().decode(stored.removePrefix(FORMAT_PREFIX))
        val cipher = cipher(Cipher.DECRYPT_MODE, accountId, bytes.copyOfRange(0, IV_BYTES))
        return String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
    }

    // 계정 ID 를 AAD 로 묶어 다른 계정 행에 옮겨 둔 값은 복호화되지 않는다.
    private fun cipher(
        mode: Int,
        accountId: Long,
        iv: ByteArray,
    ) = Cipher.getInstance(TRANSFORMATION).apply {
        init(mode, properties.tokenKey, GCMParameterSpec(TAG_BITS, iv))
        updateAAD(accountId.toString().toByteArray())
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val FORMAT_PREFIX = "v1:"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
