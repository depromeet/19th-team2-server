package com.depromeet.team2.auth.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtIssuerValidator
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import java.time.Duration
import java.time.Instant

/** 토큰 종류 클레임. API 인증은 access, 재발급은 refresh 만 받는다. */
internal const val TOKEN_TYPE = "type"
internal const val ACCESS_TOKEN_TYPE = "access"
internal const val REFRESH_TOKEN_TYPE = "refresh"

/** refresh token 의 로그인 세션 ID 클레임. 재발급해도 같은 값을 잇는다. */
internal const val SESSION_ID_CLAIM = "sid"

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthProperties::class)
class JwtConfiguration(
    @Value("\${app.deployment-env}") deploymentEnvironment: String,
) {
    init {
        require(deploymentEnvironment in setOf("dev", "test", "prod")) {
            "APP_DEPLOYMENT_ENV must be one of dev, test, or prod"
        }
    }

    @Bean
    fun jwtEncoder(properties: AuthProperties): JwtEncoder =
        NimbusJwtEncoder
            .withSecretKey(properties.signingKey)
            .algorithm(MacAlgorithm.HS256)
            .build()

    @Bean
    fun jwtDecoder(properties: AuthProperties): JwtDecoder {
        val decoder = NimbusJwtDecoder.withSecretKey(properties.signingKey).macAlgorithm(MacAlgorithm.HS256).build()
        decoder.setJwtValidator(
            DelegatingOAuth2TokenValidator(
                JwtIssuerValidator(properties.issuer),
                JwtTimestampValidator(Duration.ZERO),
                requiredClaims(),
            ),
        )
        return decoder
    }

    private fun requiredClaims() =
        OAuth2TokenValidator<Jwt> { jwt ->
            val validSubject =
                jwt.subject?.let { it.matches(ACCOUNT_ID) && it.toLongOrNull() != null } == true
            val accessToken = jwt.getClaimAsString(TOKEN_TYPE) == ACCESS_TOKEN_TYPE
            if (validSubject && accessToken && jwt.expiresAt?.isAfter(Instant.now()) == true) {
                OAuth2TokenValidatorResult.success()
            } else {
                OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token"))
            }
        }

    companion object {
        private val ACCOUNT_ID = Regex("[1-9][0-9]*")
    }
}
