package com.depromeet.team2.member.repository

import com.depromeet.team2.member.entity.MemberAccount
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import java.time.Instant

interface MemberAccountRepository : Repository<MemberAccount, Long> {
    @Query(
        """
        select account.id from MemberAccount account
        where account.loginIssuer = 'temporary' and account.temporaryCodeHash = :codeHash
        """,
    )
    fun findTemporaryAccountId(codeHash: String): Long?

    @Query(
        """
        select account.id from MemberAccount account
        where account.loginIssuer = :loginIssuer and account.loginSubject = :loginSubject
        """,
    )
    fun findAccountId(
        loginIssuer: String,
        loginSubject: String,
    ): Long?

    @Query("select account from MemberAccount account where account.id = :id")
    fun findAccount(id: Long): MemberAccount?

    /** 프로필 · 앱 제한 · 미션 설정 · 수행 기록 · refresh token 은 FK ON DELETE CASCADE 로 함께 지워진다. */
    @Modifying
    @Query("delete from MemberAccount account where account.id = :id")
    fun deleteAccount(id: Long): Int

    @Modifying
    @Query(
        value = """
            INSERT INTO member_accounts (login_issuer, login_subject, created_at, updated_at)
            VALUES (:loginIssuer, :loginSubject, :now, :now)
            ON CONFLICT (login_issuer, login_subject) DO NOTHING
        """,
        nativeQuery = true,
    )
    fun insertIfAbsent(
        loginIssuer: String,
        loginSubject: String,
        now: Instant,
    ): Int
}
