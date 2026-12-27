package com.depromeet.team2.auth.dto

import java.time.Instant

class TemporaryLoginResponse(
    val accessToken: String,
    val tokenType: String = "Bearer",
    val expiresAt: Instant,
)
