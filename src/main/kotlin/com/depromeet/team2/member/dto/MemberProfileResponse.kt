package com.depromeet.team2.member.dto

import com.fasterxml.jackson.annotation.JsonInclude
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

data class MemberProfileResponse(
    val accountId: Long,
    val nickname: String,
    val hourlyRateKrw: Long,
    val avatarId: String,
    val avatarUrl: String,
    @field:Schema(description = "프로필 최초 생성일시 (UTC)", example = "2026-12-23T10:30:00Z")
    val createdAt: Instant,
    @get:JsonInclude(JsonInclude.Include.ALWAYS)
    val avatarUrlExpiresAt: Instant? = null,
)

data class CreateMemberProfileResult(
    val created: Boolean,
    val profile: MemberProfileResponse,
)
