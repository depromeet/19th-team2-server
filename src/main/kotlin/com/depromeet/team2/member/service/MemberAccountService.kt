package com.depromeet.team2.member.service

import com.depromeet.team2.member.repository.MemberAccountRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class MemberAccountService(
    private val accounts: MemberAccountRepository,
) {
    @Transactional(readOnly = true)
    fun findTemporaryAccountId(codeHash: String): Long? = accounts.findTemporaryAccountId(codeHash)
}
