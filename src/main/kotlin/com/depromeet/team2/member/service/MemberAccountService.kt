package com.depromeet.team2.member.service

import com.depromeet.team2.member.repository.MemberAccountRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Service
class MemberAccountService(
    private val accounts: MemberAccountRepository,
) {
    @Transactional(readOnly = true)
    fun findTemporaryAccountId(codeHash: String): Long? = accounts.findTemporaryAccountId(codeHash)

    /**
     * 소셜 로그인 계정 ID 를 돌려준다. 처음이면 만든다.
     * (login_issuer, login_subject) 가 유니크라 동시에 처음 로그인해도 계정은 하나만 생긴다.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun findOrCreateAccountId(
        loginIssuer: String,
        loginSubject: String,
    ): Long {
        require(loginIssuer != TEMPORARY_LOGIN_ISSUER) { "Temporary accounts are registered manually" }
        accounts.findAccountId(loginIssuer, loginSubject)?.let { return it }
        accounts.insertIfAbsent(loginIssuer, loginSubject, LocalDateTime.now())
        return checkNotNull(accounts.findAccountId(loginIssuer, loginSubject))
    }

    companion object {
        private const val TEMPORARY_LOGIN_ISSUER = "temporary"
    }
}
