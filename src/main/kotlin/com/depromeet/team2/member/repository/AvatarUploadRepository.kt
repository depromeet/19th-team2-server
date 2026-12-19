package com.depromeet.team2.member.repository

import com.depromeet.team2.member.dto.AvatarUpload
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Repository
class AvatarUploadRepository(
    private val jdbc: JdbcClient,
) {
    fun insert(upload: AvatarUpload) {
        jdbc
            .sql(
                """
                INSERT INTO member_avatar_uploads (id, account_id, content_length, checksum_sha256, expires_at)
                VALUES (:id, :accountId, :contentLength, :checksumSha256, :expiresAt)
                """,
            ).param("id", upload.id)
            .param("accountId", upload.accountId)
            .param("contentLength", upload.contentLength)
            .param("checksumSha256", upload.checksumSha256)
            .param("expiresAt", upload.expiresAt.atOffset(ZoneOffset.UTC))
            .update()
    }

    fun find(
        accountId: Long,
        id: UUID,
    ): AvatarUpload? =
        jdbc
            .sql(
                """
                SELECT content_length, checksum_sha256, expires_at, completed
                FROM member_avatar_uploads WHERE id = :id AND account_id = :accountId
                """,
            ).param("id", id)
            .param("accountId", accountId)
            .query { row, _ ->
                AvatarUpload(
                    id,
                    accountId,
                    row.getLong("content_length"),
                    row.getString("checksum_sha256"),
                    row.getObject("expires_at", OffsetDateTime::class.java).toInstant(),
                    row.getBoolean("completed"),
                )
            }.optional()
            .orElse(null)

    fun complete(
        accountId: Long,
        id: UUID,
    ) {
        check(
            jdbc
                .sql(
                    """
                    UPDATE member_avatar_uploads SET completed = TRUE
                    WHERE id = :id AND account_id = :accountId AND NOT completed
                    """,
                ).param("id", id)
                .param("accountId", accountId)
                .update() == 1,
        )
    }

    fun deleteExpired(cutoff: Instant) {
        jdbc
            .sql("DELETE FROM member_avatar_uploads WHERE expires_at <= :cutoff")
            .param("cutoff", cutoff.atOffset(ZoneOffset.UTC))
            .update()
    }
}
