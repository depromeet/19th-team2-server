package com.depromeet.team2.member.storage

import com.depromeet.team2.member.dto.PresignedAvatarUpload
import java.time.Duration
import java.time.Instant
import java.util.UUID

interface AvatarStorage {
    fun presignUpload(
        id: UUID,
        contentLength: Long,
        checksumSha256: String,
        validity: Duration,
    ): PresignedAvatarUpload

    // 아직 객체가 없으면 null을 반환한다.
    fun matchesUpload(
        id: UUID,
        contentLength: Long,
        checksumSha256: String,
    ): Boolean?

    fun readJpegHeader(id: UUID): ByteArray?

    fun signedUrl(
        id: UUID,
        expiresAt: Instant,
    ): String

    fun delete(id: UUID)

    fun uploadsBefore(cutoff: Instant): Sequence<UUID>
}
