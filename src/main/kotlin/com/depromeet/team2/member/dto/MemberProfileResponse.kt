package com.depromeet.team2.member.dto

import com.fasterxml.jackson.annotation.JsonInclude
import java.time.Instant

data class MemberProfileResponse(
    val accountId: Long,
    val nickname: String,
    val hourlyRateKrw: Long,
    val avatarId: String,
    val avatarUrl: String,
    @get:JsonInclude(JsonInclude.Include.ALWAYS)
    val avatarUrlExpiresAt: Instant? = null,
)

data class CreateMemberProfileResult(
    val created: Boolean,
    val profile: MemberProfileResponse,
)
