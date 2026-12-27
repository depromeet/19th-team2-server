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

    // 행 잠금만으로는 동시에 처리된 로그아웃의 DELETE 가 그 사이 커밋된 교체 토큰을 보지 못한다.
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(:key)", nativeQuery = true)
    fun lockSession(key: Long): Int

    @Modifying
    @Query("delete from RefreshToken token where token.accountId = :accountId and token.expiresAt <= :now")
    fun deleteExpired(
        accountId: Long,
        now: Instant,
    ): Int
}
