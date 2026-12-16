package com.depromeet.team2.member.storage

import java.time.Instant
import java.util.UUID

interface AvatarStorage {
    fun put(
        id: UUID,
        jpeg: ByteArray,
    )

    fun signedUrl(
        id: UUID,
        expiresAt: Instant,
    ): String

    fun delete(id: UUID)

    fun uploadsBefore(cutoff: Instant): Sequence<UUID>
}
