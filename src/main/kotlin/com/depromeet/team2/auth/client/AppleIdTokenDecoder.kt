package com.depromeet.team2.auth.client

import com.depromeet.team2.auth.config.AppleProperties
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtIssuerValidator
import org.springframework.security.oauth2.jwt.JwtTimestampValidator

class AppleIdTokenDecoder(
    private val decoder: JwtDecoder,
) {
    fun decode(identityToken: String): Jwt = decoder.decode(identityToken)

    companion object {
        const val ISSUER = "https://appleid.apple.com"

        fun validator(properties: AppleProperties): OAuth2TokenValidator<Jwt> =
            DelegatingOAuth2TokenValidator(
                JwtIssuerValidator(ISSUER),
                JwtTimestampValidator(),
                OAuth2TokenValidator { jwt ->
                    val valid =
                        jwt.audience.orEmpty().contains(properties.clientId) &&
                            !jwt.subject.isNullOrBlank() &&
                            jwt.expiresAt != null
                    if (valid) {
                        OAuth2TokenValidatorResult.success()
                    } else {
                        OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token"))
                    }
                },
            )
    }
}
