package com.depromeet.team2.member.dto

import java.time.Instant

data class DefaultAvatarResponse(
    val avatarId: String,
    val avatarUrl: String,
)

data class AvatarAccess(
    val url: String,
    val expiresAt: Instant? = null,
)
