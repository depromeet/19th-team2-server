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

    @Transactional
    fun revoke(refreshToken: String) {
        val verified = verifier.verify(refreshToken)
        if (verified == null) {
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
