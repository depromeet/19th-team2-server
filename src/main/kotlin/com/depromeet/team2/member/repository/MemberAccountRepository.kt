package com.depromeet.team2.member.repository

import com.depromeet.team2.member.entity.MemberAccount
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository

interface MemberAccountRepository : Repository<MemberAccount, Long> {
    @Query(
        """
        select account.id from MemberAccount account
        where account.loginIssuer = 'temporary' and account.temporaryCodeHash = :codeHash
        """,
    )
    fun findTemporaryAccountId(codeHash: String): Long?
}
