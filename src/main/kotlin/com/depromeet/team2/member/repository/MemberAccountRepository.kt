package com.depromeet.team2.member.repository

import com.depromeet.team2.member.entity.MemberAccount
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import java.time.LocalDateTime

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
        now: LocalDateTime,
    ): Int
}
