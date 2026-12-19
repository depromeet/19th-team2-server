package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.client.AppleIdTokenDecoder
import com.depromeet.team2.auth.config.AppleProperties
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSASigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.util.Date

@Component
class AppleClientSecretFactory(
    private val properties: AppleProperties,
) {
    private val signer = ECDSASigner(properties.signingKey)

    fun create(): String {
        val now = Instant.now()
        val header = JWSHeader.Builder(JWSAlgorithm.ES256).keyID(properties.keyId).build()
        val claims =
            JWTClaimsSet
                .Builder()
                .issuer(properties.teamId)
                .subject(properties.clientId)
                .audience(AppleIdTokenDecoder.ISSUER)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(LIFETIME)))
                .build()
        return SignedJWT(header, claims).apply { sign(signer) }.serialize()
    }

    companion object {
        private val LIFETIME = Duration.ofMinutes(5)
    }
}
