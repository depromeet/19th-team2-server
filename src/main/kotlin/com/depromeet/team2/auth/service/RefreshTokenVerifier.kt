package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.config.AuthProperties
import com.depromeet.team2.auth.config.REFRESH_TOKEN_TYPE
import com.depromeet.team2.auth.config.SESSION_ID_CLAIM
import com.depromeet.team2.auth.config.TOKEN_TYPE
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.security.oauth2.jwt.JwtIssuerValidator
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.UUID

/**
 * refresh token(JWT)의 서명 · 발급자 · 만료 · 종류(type=refresh)를 확인한다.
 * API 인증용 `JwtDecoder` 빈과 섞이지 않도록 빈으로 등록하지 않고 여기서만 쓴다.
 */
@Component
class RefreshTokenVerifier(
    properties: AuthProperties,
) {
    private val decoder =
        NimbusJwtDecoder.withSecretKey(properties.signingKey).macAlgorithm(MacAlgorithm.HS256).build().apply {
            setJwtValidator(
                DelegatingOAuth2TokenValidator(
                    JwtIssuerValidator(properties.issuer),
                    JwtTimestampValidator(Duration.ZERO),
                    refreshClaims(),
                ),
            )
        }

    /** 유효하면 계정 ID 와 세션 ID, 아니면 null */
    fun verify(token: String): VerifiedRefreshToken? {
        val jwt =
            try {
                decoder.decode(token)
            } catch (_: JwtException) {
                return null
            }
        val accountId = jwt.subject?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        val sessionId = jwt.getClaimAsString(SESSION_ID_CLAIM)?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        return sessionId?.let { VerifiedRefreshToken(accountId, it) }
    }

    private fun refreshClaims() =
        OAuth2TokenValidator<Jwt> { jwt ->
            val valid = jwt.getClaimAsString(TOKEN_TYPE) == REFRESH_TOKEN_TYPE && jwt.expiresAt != null
            if (valid) {
                OAuth2TokenValidatorResult.success()
            } else {
                OAuth2TokenValidatorResult.failure(
                    OAuth2Error("invalid_token"),
                )
            }
        }
}

class VerifiedRefreshToken(
    val accountId: Long,
    val sessionId: UUID,
)
