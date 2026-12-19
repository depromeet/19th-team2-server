package com.depromeet.team2.auth.repository

import com.depromeet.team2.auth.entity.RefreshToken
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import java.time.Instant
import java.util.UUID

interface RefreshTokenRepository : Repository<RefreshToken, Long> {
    fun save(token: RefreshToken): RefreshToken

    fun delete(token: RefreshToken)

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select token from RefreshToken token where token.tokenHash = :tokenHash")
    fun findForUpdate(tokenHash: String): RefreshToken?

    @Modifying
    @Query("delete from RefreshToken token where token.tokenHash = :tokenHash")
    fun deleteByTokenHash(tokenHash: String): Int

    @Modifying
    @Query("delete from RefreshToken token where token.accountId = :accountId and token.sessionId = :sessionId")
    fun deleteSession(
        accountId: Long,
        sessionId: UUID,
    ): Int

    /**
     * 같은 세션의 재발급 · 로그아웃을 트랜잭션 끝까지 하나씩 처리한다.
     * 행 잠금만으로는 로그아웃의 DELETE 가 시작된 뒤 커밋된 교체 토큰을 보지 못할 수 있다.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(:key)", nativeQuery = true)
    fun lockSession(key: Long): Int

    @Modifying
    @Query("delete from RefreshToken token where token.accountId = :accountId and token.expiresAt <= :now")
    fun deleteExpired(
        accountId: Long,
        now: Instant,
    ): Int
}
