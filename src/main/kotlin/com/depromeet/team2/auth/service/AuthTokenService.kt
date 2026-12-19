package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.dto.AuthTokenResponse
import com.depromeet.team2.auth.entity.RefreshToken
import com.depromeet.team2.auth.exception.InvalidRefreshTokenException
import com.depromeet.team2.auth.repository.RefreshTokenRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant

/**
 * 소셜 로그인용 access · refresh token(둘 다 JWT) 발급, 재발급(교체), 폐기.
 * refresh token 은 서명만으로 통과시키지 않고 DB 에 저장된 것만 인정한다. (로그아웃 · 교체 즉시 무효)
 * DB 에는 원문 대신 SHA-256 해시만 둔다.
 */
@Service
class AuthTokenService(
    private val refreshTokens: RefreshTokenRepository,
    private val jwts: JwtTokenIssuer,
    private val verifier: RefreshTokenVerifier,
) {
    @Transactional
    fun issue(accountId: Long): AuthTokenResponse {
        refreshTokens.deleteExpired(accountId, Instant.now())
        return issueTokens(accountId)
    }

    /** 쓴 refresh token 은 지우고 새로 발급한다. 같은 토큰으로 동시에 요청하면 하나만 성공한다. */
    @Transactional
    fun reissue(refreshToken: String): AuthTokenResponse {
        val accountId = verifier.verify(refreshToken) ?: throw InvalidRefreshTokenException
        val stored = refreshTokens.findForUpdate(hash(refreshToken)) ?: throw InvalidRefreshTokenException
        if (stored.accountId != accountId || stored.isExpired(Instant.now())) throw InvalidRefreshTokenException
        refreshTokens.delete(stored)
        return issueTokens(accountId)
    }

    /** 없거나 이미 폐기된 토큰이어도 성공으로 본다. */
    @Transactional
    fun revoke(refreshToken: String) {
        refreshTokens.deleteByTokenHash(hash(refreshToken))
    }

    private fun issueTokens(accountId: Long): AuthTokenResponse {
        val access = jwts.issueAccess(accountId, ACCESS_TOKEN_LIFETIME)
        val refresh = jwts.issueRefresh(accountId, REFRESH_TOKEN_LIFETIME)
        refreshTokens.save(RefreshToken(accountId, hash(refresh.value), refresh.expiresAt))
        return AuthTokenResponse(
            accessToken = access.value,
            accessTokenExpiresAt = access.expiresAt,
            refreshToken = refresh.value,
            refreshTokenExpiresAt = refresh.expiresAt,
        )
    }

    private fun hash(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)).toHexString()

    companion object {
        private val ACCESS_TOKEN_LIFETIME = Duration.ofHours(1)
        private val REFRESH_TOKEN_LIFETIME = Duration.ofDays(30)
    }
}
