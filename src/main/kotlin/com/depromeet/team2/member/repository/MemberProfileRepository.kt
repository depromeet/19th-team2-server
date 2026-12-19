package com.depromeet.team2.member.repository

import com.depromeet.team2.member.entity.MemberProfile
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import java.time.LocalDateTime

interface MemberProfileRepository : Repository<MemberProfile, Long> {
    fun existsById(id: Long): Boolean

    fun existsByAvatarId(avatarId: String): Boolean

    fun findByAccountId(accountId: Long): MemberProfile?

    fun existsByAccountId(accountId: Long): Boolean

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select profile from MemberProfile profile where profile.accountId = :accountId")
    fun findForUpdate(accountId: Long): MemberProfile?

    @Modifying
    @Query(
        value = """
            INSERT INTO member_profiles (account_id, hourly_rate_krw, nickname, avatar_id, created_at, updated_at)
            VALUES (:accountId, :hourlyRateKrw, :nickname, :avatarId, :now, :now)
            ON CONFLICT (account_id) DO NOTHING
        """,
        nativeQuery = true,
    )
    fun insertIfAbsent(
        accountId: Long,
        hourlyRateKrw: Long,
        nickname: String,
        avatarId: String,
        now: LocalDateTime,
    ): Int
}
