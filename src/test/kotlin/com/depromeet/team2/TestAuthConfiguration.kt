package com.depromeet.team2

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.test.context.DynamicPropertyRegistrar
import java.security.SecureRandom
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
        }
}

const val TEST_KAKAO_APP_ID = 1234L

const val TEST_KAKAO_ADMIN_KEY = "test-admin-key"
