package com.depromeet.team2.member.dto

import com.depromeet.team2.global.config.StrictLongDeserializer
import com.depromeet.team2.global.config.StrictStringDeserializer
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Pattern
import tools.jackson.databind.annotation.JsonDeserialize
import java.time.Instant
import java.util.UUID

data class CreateAvatarUploadRequest(
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictLongDeserializer::class)
    @field:Min(1)
    @field:Max(5 * 1024 * 1024L)
    val contentLength: Long,
    @param:JsonDeserialize(using = StrictStringDeserializer::class)
    @field:Pattern(regexp = "[A-Za-z0-9+/]{42}[AEIMQUYcgkosw048]=", message = "SHA-256을 Base64로 입력해야 합니다.")
    val checksumSha256: String,
)

data class AvatarUploadResponse(
    val uploadId: UUID,
    val uploadUrl: String,
    val headers: Map<String, String>,
    val uploadUrlExpiresAt: Instant,
    val completeBy: Instant,
)

data class PresignedAvatarUpload(
    val url: String,
    val headers: Map<String, String>,
    val expiresAt: Instant,
)

data class AvatarUpload(
    val id: UUID,
    val accountId: Long,
    val contentLength: Long,
    val checksumSha256: String,
    val expiresAt: Instant,
    val completed: Boolean = false,
)
