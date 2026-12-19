package com.depromeet.team2.auth.repository

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
class AppleCredentialRepository(
    private val jdbc: JdbcClient,
) {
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
            .param("refreshToken", refreshToken)
            .update()
    }

    fun findRefreshToken(accountId: Long): String? =
        jdbc
            .sql("SELECT refresh_token FROM apple_refresh_tokens WHERE account_id = :accountId")
            .param("accountId", accountId)
            .query(String::class.java)
            .optional()
            .orElse(null)
}
