package com.depromeet.team2

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.test.context.DynamicPropertyRegistrar
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.util.Base64

@TestConfiguration(proxyBeanMethods = false)
class TestAuthConfiguration {
    private val secret = Base64.getEncoder().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))

    @Bean
    fun jwtSigningKeyProperties() =
        DynamicPropertyRegistrar { registry ->
            registry.add("AUTH_JWT_SECRET_BASE64") { secret }
            registry.add("KAKAO_APP_ID") { TEST_KAKAO_APP_ID }
            registry.add("KAKAO_ADMIN_KEY") { TEST_KAKAO_ADMIN_KEY }
            registry.add("APPLE_CLIENT_ID") { TEST_APPLE_CLIENT_ID }
            registry.add("APPLE_TEAM_ID") { TEST_APPLE_TEAM_ID }
            registry.add("APPLE_KEY_ID") { TEST_APPLE_KEY_ID }
            registry.add("APPLE_PRIVATE_KEY") { TEST_APPLE_PRIVATE_KEY_PEM }
            registry.add("APPLE_TOKEN_ENCRYPTION_KEY") { TEST_APPLE_TOKEN_ENCRYPTION_KEY }
        }
}

const val TEST_KAKAO_APP_ID = 1234L

const val TEST_KAKAO_ADMIN_KEY = "test-admin-key"

const val TEST_APPLE_TEAM_ID = "TEAMID1234"

const val TEST_APPLE_KEY_ID = "KEYID12345"

const val TEST_APPLE_CLIENT_ID = "cloud.pauz.app"

val TEST_APPLE_TOKEN_ENCRYPTION_KEY: String =
    Base64.getEncoder().encodeToString(
        ByteArray(32).also(SecureRandom()::nextBytes),
    )

/** client_secret 서명용 (Sign in with Apple .p8 대신) */
val TEST_APPLE_KEY_PAIR: KeyPair =
    KeyPairGenerator
        .getInstance("EC")
        .apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()

val TEST_APPLE_PRIVATE_KEY_PEM: String =
    "-----BEGIN PRIVATE KEY-----\n" +
        Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(TEST_APPLE_KEY_PAIR.private.encoded) +
        "\n-----END PRIVATE KEY-----\n"
