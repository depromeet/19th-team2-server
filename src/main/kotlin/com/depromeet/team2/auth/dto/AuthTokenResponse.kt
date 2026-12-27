package com.depromeet.team2.auth.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

class AuthTokenResponse(
    val accessToken: String,
    val tokenType: String = "Bearer",
    val accessTokenExpiresAt: Instant,
    val refreshToken: String,
    val refreshTokenExpiresAt: Instant,
)

class SocialLoginResponse(
    val accessToken: String,
    val tokenType: String,
    val accessTokenExpiresAt: Instant,
    val refreshToken: String,
    val refreshTokenExpiresAt: Instant,
    @field:Schema(
        description = "프로필(시급)을 만들었는지. false 면 온보딩을 진행하고 POST /api/v1/me/profile 로 가입을 마친다",
    )
    val hasProfile: Boolean,
) {
    constructor(tokens: AuthTokenResponse, hasProfile: Boolean) : this(
        accessToken = tokens.accessToken,
        tokenType = tokens.tokenType,
        accessTokenExpiresAt = tokens.accessTokenExpiresAt,
        refreshToken = tokens.refreshToken,
        refreshTokenExpiresAt = tokens.refreshTokenExpiresAt,
        hasProfile = hasProfile,
    )
}
