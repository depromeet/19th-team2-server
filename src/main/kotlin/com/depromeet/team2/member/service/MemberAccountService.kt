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
        accounts.insertIfAbsent(loginIssuer, loginSubject, Instant.now())
        return checkNotNull(accounts.findAccountId(loginIssuer, loginSubject))
    }

    @Transactional(readOnly = true)
    fun findLogin(accountId: Long): MemberLogin? =
        accounts.findAccount(accountId)?.let { MemberLogin(it.loginIssuer, it.loginSubject) }

    /**
     * 계정과 그 계정의 모든 데이터를 지운다. 업로드한 프로필 사진은 커밋 후 저장소에서 지운다.
     * 이미 없는 계정이면 false
     */
    @Transactional
    fun delete(accountId: Long): Boolean {
        profiles.findByAccountId(accountId)?.let { avatars.deleteAfterCommit(it.avatarId) }
        return accounts.deleteAccount(accountId) == 1
    }

    companion object {
        private const val TEMPORARY_LOGIN_ISSUER = "temporary"
    }
}
