package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.config.AuthProperties
import com.depromeet.team2.auth.dto.TemporaryLoginResponse
import com.depromeet.team2.auth.exception.InvalidTemporaryLoginCodeException
import com.depromeet.team2.member.service.MemberAccountService
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

@Service
class TemporaryLoginService(
    private val accounts: MemberAccountService,
    private val properties: AuthProperties,
    private val encoder: JwtEncoder,
) {
    fun login(code: String): TemporaryLoginResponse {
        val codeHash = MessageDigest.getInstance("SHA-256").digest(code.toByteArray(Charsets.UTF_8)).toHexString()
        val accountId = accounts.findTemporaryAccountId(codeHash) ?: throw InvalidTemporaryLoginCodeException
        val expiresAt = Instant.now().truncatedTo(ChronoUnit.SECONDS).plus(TOKEN_LIFETIME)
        val claims =
            JwtClaimsSet
                .builder()
                .subject(accountId.toString())
                .issuer(properties.issuer)
                .expiresAt(expiresAt)
                .build()
        val header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build()
        val token = encoder.encode(JwtEncoderParameters.from(header, claims))
        return TemporaryLoginResponse(accessToken = token.tokenValue, expiresAt = expiresAt)
    }

    companion object {
        private val TOKEN_LIFETIME = Duration.ofDays(7)
    }
}
