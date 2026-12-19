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
import java.util.UUID

/**
 * 소셜 로그인용 access · refresh token(둘 다 JWT) 발급, 재발급(교체), 폐기.
 * refresh token 은 서명만으로 통과시키지 않고 DB 에 저장된 것만 인정한다. (로그아웃 · 교체 즉시 무효)
 * DB 에는 원문 대신 SHA-256 해시만 둔다.
 * 로그인마다 세션(sid)을 새로 만들고, 재발급은 같은 세션을 잇고, 로그아웃은 그 세션을 통째로 끝낸다.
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
        return issueTokens(accountId, UUID.randomUUID())
    }

    /** 쓴 refresh token 은 지우고 같은 세션으로 새로 발급한다. 같은 토큰으로 동시에 요청하면 하나만 성공한다. */
    @Transactional
    fun reissue(refreshToken: String): AuthTokenResponse {
        val verified = verifier.verify(refreshToken) ?: throw InvalidRefreshTokenException
        refreshTokens.lockSession(lockKey(verified.sessionId))
        val stored = refreshTokens.findForUpdate(hash(refreshToken)) ?: throw InvalidRefreshTokenException
        val sameSession = stored.accountId == verified.accountId && stored.sessionId == verified.sessionId
        if (!sameSession || stored.isExpired(Instant.now())) throw InvalidRefreshTokenException
        refreshTokens.delete(stored)
        return issueTokens(verified.accountId, verified.sessionId)
    }

    /**
     * 이 토큰의 로그인 세션을 끝낸다. 그 사이 재발급된 교체 토큰도 같이 무효가 된다.
     * 없거나 이미 폐기된 토큰이어도 성공으로 본다.
     */
    @Transactional
    fun revoke(refreshToken: String) {
        val verified = verifier.verify(refreshToken)
        if (verified == null) {
            // 만료 · 형식 오류 토큰은 세션을 믿을 수 없으므로 그 토큰만 지운다.
            refreshTokens.deleteByTokenHash(hash(refreshToken))
            return
        }
        refreshTokens.lockSession(lockKey(verified.sessionId))
        refreshTokens.deleteSession(verified.accountId, verified.sessionId)
    }

    private fun issueTokens(
        accountId: Long,
        sessionId: UUID,
    ): AuthTokenResponse {
        val access = jwts.issueAccess(accountId, ACCESS_TOKEN_LIFETIME)
        val refresh = jwts.issueRefresh(accountId, sessionId, REFRESH_TOKEN_LIFETIME)
        refreshTokens.save(RefreshToken(accountId, sessionId, hash(refresh.value), refresh.expiresAt))
        return AuthTokenResponse(
            accessToken = access.value,
            accessTokenExpiresAt = access.expiresAt,
            refreshToken = refresh.value,
            refreshTokenExpiresAt = refresh.expiresAt,
        )
    }

    private fun lockKey(sessionId: UUID): Long = sessionId.mostSignificantBits xor sessionId.leastSignificantBits

    private fun hash(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)).toHexString()

    companion object {
        private val ACCESS_TOKEN_LIFETIME = Duration.ofHours(1)
        private val REFRESH_TOKEN_LIFETIME = Duration.ofDays(30)
    }
}
