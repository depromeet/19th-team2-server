package com.depromeet.team2.member.service

import com.depromeet.team2.member.dto.MemberLogin
import com.depromeet.team2.member.repository.MemberAccountRepository
import com.depromeet.team2.member.repository.MemberProfileRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

@Service
class MemberAccountService(
    private val accounts: MemberAccountRepository,
    private val profiles: MemberProfileRepository,
    private val avatars: MemberAvatarService,
) {
    @Transactional(readOnly = true)
    fun findTemporaryAccountId(codeHash: String): Long? = accounts.findTemporaryAccountId(codeHash)

    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun findOrCreateAccountId(
        loginIssuer: String,
        loginSubject: String,
    ): Long {
        require(loginIssuer != TEMPORARY_LOGIN_ISSUER) { "Temporary accounts are registered manually" }
        accounts.findAccountId(loginIssuer, loginSubject)?.let { return it }
        accounts.insertIfAbsent(loginIssuer, loginSubject, Instant.now())
        return checkNotNull(accounts.findAccountId(loginIssuer, loginSubject))
    }

    @Transactional(readOnly = true)
    fun findLogin(accountId: Long): MemberLogin? =
        accounts.findAccount(accountId)?.let { MemberLogin(it.loginIssuer, it.loginSubject) }

    @Transactional
    fun delete(accountId: Long): Boolean {
        profiles.findByAccountId(accountId)?.let { avatars.deleteAfterCommit(it.avatarId) }
        return accounts.deleteAccount(accountId) == 1
    }

    companion object {
        private const val TEMPORARY_LOGIN_ISSUER = "temporary"
    }
}
