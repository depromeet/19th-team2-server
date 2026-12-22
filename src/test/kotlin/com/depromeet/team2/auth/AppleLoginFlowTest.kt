package com.depromeet.team2.auth

import com.depromeet.team2.TEST_APPLE_CLIENT_ID
import com.depromeet.team2.TEST_APPLE_KEY_ID
import com.depromeet.team2.TEST_APPLE_KEY_PAIR
import com.depromeet.team2.TEST_APPLE_TEAM_ID
import com.depromeet.team2.TestAuthConfiguration
import com.depromeet.team2.TestcontainersConfiguration
import com.depromeet.team2.auth.client.AppleApiClient
import com.depromeet.team2.auth.client.AppleIdTokenDecoder
import com.depromeet.team2.auth.client.AppleTokenResponse
import com.depromeet.team2.auth.config.AppleProperties
import com.depromeet.team2.auth.repository.AppleCredentialRepository
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSAVerifier
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.post
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.ResourceAccessException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.time.Instant
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@SpringBootTest(properties = ["APP_DEPLOYMENT_ENV=prod"])
@AutoConfigureMockMvc
@Import(TestAuthConfiguration::class, TestcontainersConfiguration::class, AppleLoginFlowTest.FakeApple::class)
class AppleLoginFlowTest {
    @Autowired
    private lateinit var mvc: MockMvc

    @Autowired
    private lateinit var mapper: ObjectMapper

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var credentials: AppleCredentialRepository

    @BeforeEach
    fun clearCalls() {
        exchanges.clear()
        revokes.clear()
    }

    @Test
    fun `처음 로그인하면 계정을 만들고 Apple refresh token 을 암호화해 저장하며, 다시 로그인하면 같은 계정에 최신 값으로 바꾼다`() {
        val appleId = newAppleId()

        val first = appleLogin(identityToken(appleId), code("code-1", appleId)).andExpect { status { isOk() } }.result()
        assertFalse(first.path("hasProfile").asBoolean())
        val accountId = accountIdOf(appleId)
        assertEquals(refreshToken(code("code-1", appleId)), credentials.findRefreshToken(accountId))
        assertFalse(storedRefreshToken(accountId).contains("apple-refresh"))

        appleLogin(identityToken(appleId), code("code-2", appleId)).andExpect { status { isOk() } }
        assertEquals(accountId, accountIdOf(appleId))
        assertEquals(refreshToken(code("code-2", appleId)), credentials.findRefreshToken(accountId))
        verifyClientSecret(exchanges.last().clientSecret)
        assertEquals(TEST_APPLE_CLIENT_ID, exchanges.last().clientId)
    }

    @Test
    fun `identity token 이 위조 · 만료됐거나 발급자 · 대상이 다르면 401 이고 Apple 토큰 교환을 하지 않는다`() {
        val appleId = newAppleId()
        val otherKey = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val invalid =
            listOf(
                identityToken(appleId, signer = otherKey.private as RSAPrivateKey),
                identityToken(appleId, expiresAt = Instant.now().minusSeconds(3600)),
                identityToken(appleId, issuer = "https://evil.example"),
                identityToken(appleId, audience = "com.other.app"),
                "not-a-jwt",
            )
        invalid.forEach { token ->
            appleLogin(token, "code").andExpect {
                status { isUnauthorized() }
                jsonPath("$.code") { value("AUTH_APPLE_INVALID_TOKEN") }
            }
        }
        assertTrue(exchanges.isEmpty())
    }

    @Test
    fun `authorization code 가 만료됐으면 401, Apple 장애면 502 이고 계정을 만들지 않는다`() {
        val appleId = newAppleId()
        appleLogin(identityToken(appleId), EXPIRED_CODE).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTH_APPLE_INVALID_CODE") }
        }
        appleLogin(identityToken(appleId), APPLE_DOWN_CODE).andExpect {
            status { isBadGateway() }
            jsonPath("$.code") { value("AUTH_APPLE_UNAVAILABLE") }
        }
        assertEquals(0, accountCount(appleId))
    }

    @Test
    fun `authorization code 가 identity token 과 다른 사용자 것이면 401 이고 계정과 토큰을 저장하지 않는다`() {
        val appleId = newAppleId()
        val other = newAppleId()
        appleLogin(identityToken(appleId), code("code-x", other)).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTH_APPLE_INVALID_CODE") }
        }
        assertEquals(0, accountCount(appleId))
        assertEquals(0, accountCount(other))
    }

    @Test
    fun `탈퇴하면 저장한 Apple refresh token 을 revoke 하고 계정을 지운다`() {
        val appleId = newAppleId()
        val access =
            appleLogin(identityToken(appleId), code("code-w", appleId))
                .andExpect {
                    status { isOk() }
                }.result()
                .path("accessToken")
                .asString()
        val accountId = accountIdOf(appleId)

        mvc.delete("/api/v1/me") { header(HttpHeaders.AUTHORIZATION, "Bearer $access") }.andExpect { status { isOk() } }

        assertEquals(listOf(refreshToken(code("code-w", appleId))), revokes.map { it.token })
        assertEquals("refresh_token", revokes.single().tokenTypeHint)
        verifyClientSecret(revokes.single().clientSecret)
        assertEquals(0, accountCount(appleId))
        assertEquals(
            0,
            jdbc
                .sql(
                    "SELECT count(*) FROM apple_refresh_tokens WHERE account_id = :id",
                ).param("id", accountId)
                .query(Int::class.java)
                .single(),
        )
    }

    @Test
    fun `revoke 가 실패하거나 이미 무효인 토큰(invalid_grant)이어도 탈퇴한다`() {
        listOf(REVOKE_DOWN_CODE, REVOKE_INVALID_CODE).forEach { label ->
            val appleId = newAppleId()
            val access =
                appleLogin(identityToken(appleId), code(label, appleId))
                    .andExpect {
                        status { isOk() }
                    }.result()
                    .path("accessToken")
                    .asString()
            mvc
                .delete(
                    "/api/v1/me",
                ) { header(HttpHeaders.AUTHORIZATION, "Bearer $access") }
                .andExpect { status { isOk() } }
            assertEquals(0, accountCount(appleId))
        }
        assertEquals(2, revokes.size)
    }

    private fun appleLogin(
        identityToken: String,
        code: String,
    ) = mvc.post("/api/v1/auth/login/apple") {
        contentType = MediaType.APPLICATION_JSON
        content = """{"identityToken":"$identityToken","authorizationCode":"$code"}"""
    }

    private fun org.springframework.test.web.servlet.ResultActionsDsl.result(): JsonNode =
        mapper.readTree(andReturn().response.contentAsString).path("result")

    private fun verifyClientSecret(secret: String) {
        val jwt = SignedJWT.parse(secret)
        assertTrue(jwt.verify(ECDSAVerifier(TEST_APPLE_KEY_PAIR.public as ECPublicKey)))
        assertEquals(JWSAlgorithm.ES256, jwt.header.algorithm)
        assertEquals(TEST_APPLE_KEY_ID, jwt.header.keyID)
        assertEquals(TEST_APPLE_TEAM_ID, jwt.jwtClaimsSet.issuer)
        assertEquals(TEST_APPLE_CLIENT_ID, jwt.jwtClaimsSet.subject)
        assertEquals(listOf("https://appleid.apple.com"), jwt.jwtClaimsSet.audience)
        assertTrue(
            jwt.jwtClaimsSet.expirationTime
                .toInstant()
                .isAfter(Instant.now()),
        )
    }

    private fun accountIdOf(appleId: String): Long =
        jdbc
            .sql("SELECT id FROM member_accounts WHERE login_issuer = 'apple' AND login_subject = :s")
            .param("s", appleId)
            .query(Long::class.java)
            .single()

    private fun accountCount(appleId: String): Int =
        jdbc
            .sql("SELECT count(*) FROM member_accounts WHERE login_issuer = 'apple' AND login_subject = :s")
            .param("s", appleId)
            .query(Int::class.java)
            .single()

    private fun storedRefreshToken(accountId: Long): String =
        jdbc
            .sql("SELECT refresh_token FROM apple_refresh_tokens WHERE account_id = :id")
            .param("id", accountId)
            .query(String::class.java)
            .single()

    private fun code(
        label: String,
        appleId: String,
    ) = "$label:$appleId"

    private fun newAppleId() = "001234.${UUID.randomUUID().toString().replace("-", "")}.0123"

    data class Exchange(
        val clientId: String,
        val clientSecret: String,
        val code: String,
    )

    data class Revoke(
        val clientSecret: String,
        val token: String,
        val tokenTypeHint: String,
    )

    @TestConfiguration(proxyBeanMethods = false)
    class FakeApple {
        @Bean
        @Primary
        fun testAppleIdTokenDecoder(properties: AppleProperties): AppleIdTokenDecoder {
            val decoder = NimbusJwtDecoder.withPublicKey(APPLE_SIGNING_KEY.public as RSAPublicKey).build()
            decoder.setJwtValidator(AppleIdTokenDecoder.validator(properties))
            return AppleIdTokenDecoder(decoder)
        }

        @Bean
        @Primary
        fun fakeAppleApiClient(): AppleApiClient =
            object : AppleApiClient {
                override fun token(
                    clientId: String,
                    clientSecret: String,
                    code: String,
                    grantType: String,
                ): AppleTokenResponse {
                    exchanges.add(Exchange(clientId, clientSecret, code))
                    return when (code) {
                        EXPIRED_CODE -> throw appleError(HttpStatus.BAD_REQUEST, "invalid_grant")
                        APPLE_DOWN_CODE -> throw ResourceAccessException("Read timed out")
                        else -> AppleTokenResponse(refreshToken(code), identityToken(code.substringAfter(':')))
                    }
                }

                override fun revoke(
                    clientId: String,
                    clientSecret: String,
                    token: String,
                    tokenTypeHint: String,
                ) {
                    revokes.add(Revoke(clientSecret, token, tokenTypeHint))
                    when (token.substringBefore(':')) {
                        refreshToken(REVOKE_DOWN_CODE) -> throw ResourceAccessException("Read timed out")
                        refreshToken(REVOKE_INVALID_CODE) -> throw appleError(HttpStatus.BAD_REQUEST, "invalid_grant")
                    }
                }
            }
    }

    companion object {
        private val exchanges = ConcurrentLinkedQueue<Exchange>()
        private val revokes = ConcurrentLinkedQueue<Revoke>()

        /** Apple 의 identity token 서명 키 대신 */
        private val APPLE_SIGNING_KEY = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

        private const val EXPIRED_CODE = "expired-code"
        private const val APPLE_DOWN_CODE = "apple-down"
        private const val REVOKE_DOWN_CODE = "revoke-down"
        private const val REVOKE_INVALID_CODE = "revoke-invalid"

        /** 가짜 Apple 은 code 의 ':' 뒤를 Apple 사용자 ID 로 보고 refresh token · id_token 을 만든다. */
        private fun refreshToken(code: String) = "apple-refresh-$code"

        private fun identityToken(
            subject: String,
            issuer: String = "https://appleid.apple.com",
            audience: String = TEST_APPLE_CLIENT_ID,
            expiresAt: Instant = Instant.now().plusSeconds(600),
            signer: RSAPrivateKey = APPLE_SIGNING_KEY.private as RSAPrivateKey,
        ): String {
            val claims =
                JWTClaimsSet
                    .Builder()
                    .issuer(issuer)
                    .audience(audience)
                    .subject(subject)
                    .issueTime(Date())
                    .expirationTime(Date.from(expiresAt))
                    .build()
            return SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID("apple-test").build(), claims)
                .apply { sign(RSASSASigner(signer)) }
                .serialize()
        }

        private fun appleError(
            status: HttpStatus,
            error: String,
        ) = HttpClientErrorException.create(
            status,
            status.reasonPhrase,
            HttpHeaders(),
            """{"error":"$error"}""".toByteArray(),
            Charsets.UTF_8,
        )
    }
}
