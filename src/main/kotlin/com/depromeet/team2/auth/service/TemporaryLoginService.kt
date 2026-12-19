package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.dto.TemporaryLoginResponse
import com.depromeet.team2.auth.exception.InvalidTemporaryLoginCodeException
import com.depromeet.team2.member.service.MemberAccountService
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.time.Duration

@Service
class TemporaryLoginService(
    private val accounts: MemberAccountService,
    private val tokens: JwtTokenIssuer,
) {
    fun login(code: String): TemporaryLoginResponse {
        val codeHash = MessageDigest.getInstance("SHA-256").digest(code.toByteArray(Charsets.UTF_8)).toHexString()
        val accountId = accounts.findTemporaryAccountId(codeHash) ?: throw InvalidTemporaryLoginCodeException
        val token = tokens.issueAccess(accountId, TOKEN_LIFETIME)
        return TemporaryLoginResponse(accessToken = token.value, expiresAt = token.expiresAt)
    }

    companion object {
        private val TOKEN_LIFETIME = Duration.ofDays(7)
    }
}
