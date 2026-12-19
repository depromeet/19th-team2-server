package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.config.ACCESS_TOKEN_TYPE
import com.depromeet.team2.auth.config.AuthProperties
import com.depromeet.team2.auth.config.REFRESH_TOKEN_TYPE
import com.depromeet.team2.auth.config.SESSION_ID_CLAIM
import com.depromeet.team2.auth.config.TOKEN_TYPE
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * 계정 ID 를 subject 로 담은 JWT 를 만든다.
 * - access token: API 인증용(`type=access`). 검증 규칙은 `JwtConfiguration`
 * - refresh token: 재발급용(`type=refresh`). API 인증에는 쓸 수 없고, `sid` 로 로그인 세션을 잇고, `jti` 로 매번 다른 값이 나온다
 */
@Component
class JwtTokenIssuer(
    private val properties: AuthProperties,
    private val encoder: JwtEncoder,
) {
    fun issueAccess(
        accountId: Long,
        lifetime: Duration,
    ): IssuedToken = issue(accountId, lifetime) { it.claim(TOKEN_TYPE, ACCESS_TOKEN_TYPE) }

    fun issueRefresh(
        accountId: Long,
        sessionId: UUID,
        lifetime: Duration,
    ): IssuedToken =
        issue(accountId, lifetime) {
            it
                .id(UUID.randomUUID().toString())
                .claim(TOKEN_TYPE, REFRESH_TOKEN_TYPE)
                .claim(SESSION_ID_CLAIM, sessionId.toString())
        }

    private fun issue(
        accountId: Long,
        lifetime: Duration,
        customize: (JwtClaimsSet.Builder) -> Unit,
    ): IssuedToken {
        val issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val expiresAt = issuedAt.plus(lifetime)
        val claims =
            JwtClaimsSet
                .builder()
                .subject(accountId.toString())
                .issuer(properties.issuer)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .also(customize)
                .build()
        val header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build()
        return IssuedToken(encoder.encode(JwtEncoderParameters.from(header, claims)).tokenValue, expiresAt)
    }
}

class IssuedToken(
    val value: String,
    val expiresAt: Instant,
)
