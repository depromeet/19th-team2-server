package com.depromeet.team2.member

import com.depromeet.team2.TestAuthConfiguration
import com.depromeet.team2.TestcontainersConfiguration
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import tools.jackson.databind.ObjectMapper
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@SpringBootTest(properties = ["APP_DEPLOYMENT_ENV=prod"])
@AutoConfigureMockMvc
@Import(TestAuthConfiguration::class, TestcontainersConfiguration::class)
class MemberAuthFlowTest {
    @Autowired
    private lateinit var mvc: MockMvc

    @Autowired
    private lateinit var mapper: ObjectMapper

    @Autowired
    private lateinit var encoder: JwtEncoder

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Test
    fun `운영에서 임시 로그인 후 프로필을 생성하고 조회하고 수정한다`() {
        saveTemporaryAccount("first", firstCode)
        saveTemporaryAccount("second", secondCode)
        val token = login(firstCode)
        val claims = mapper.readTree(Base64.getUrlDecoder().decode(token.split('.')[1]))
        assertEquals("team2-server-prod", claims.path("iss").asString())
        assertFalse(claims.has("aud"))
        val headers = "Bearer $token"

        mvc.get(PROFILE) { header(HttpHeaders.AUTHORIZATION, headers) }.andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("MEMBER_PROFILE_NOT_FOUND") }
        }

        val created =
            mvc
                .post(PROFILE) {
                    header(HttpHeaders.AUTHORIZATION, headers)
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"hourlyRateKrw":12000}"""
                }.andExpect {
                    status { isCreated() }
                    header { string(HttpHeaders.LOCATION, PROFILE) }
                    jsonPath("$.code") { value("CREATED") }
                    jsonPath("$.result.hourlyRateKrw") { value(12000) }
                    jsonPath("$.result.avatarUrlExpiresAt") { value(nullValue()) }
                }.andReturn()
                .response.contentAsString
        val first = mapper.readTree(created).path("result")
        assertTrue(first.path("nickname").asString().matches(Regex("\\S+ \\S+")))
        assertEquals("default", first.path("avatarId").asString())
        assertTrue(first.path("avatarUrl").asString().startsWith("https://"))
        assertTrue(first.path("avatarUrl").asString().endsWith("/avatars/defaults/default-v1.webp"))
        mvc.get("/avatars/defaults/default-v1.webp").andExpect {
            status { isOk() }
            content { contentType("image/webp") }
        }
        val createdAt = first.path("createdAt").asString()
        val storedCreatedAt =
            jdbc
                .sql("SELECT created_at FROM member_profiles WHERE account_id = :accountId")
                .param("accountId", first.path("accountId").asLong())
                .query { row, _ -> row.getObject("created_at", OffsetDateTime::class.java).toInstant() }
                .single()
        assertEquals(storedCreatedAt, Instant.parse(createdAt))

        val refreshed = login(firstCode)

        val repeated =
            mvc
                .post(PROFILE) {
                    header(HttpHeaders.AUTHORIZATION, "Bearer $refreshed")
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"hourlyRateKrw":12000}"""
                }.andExpect {
                    status { isOk() }
                    jsonPath("$.code") { value("OK") }
                }.andReturn()
                .response.contentAsString
        assertEquals(first, mapper.readTree(repeated).path("result"))

        mvc
            .post(PROFILE) {
                header(HttpHeaders.AUTHORIZATION, headers)
                contentType = MediaType.APPLICATION_JSON
                content = """{"hourlyRateKrw":12001}"""
            }.andExpect {
                status { isConflict() }
                jsonPath("$.code") { value("MEMBER_PROFILE_ALREADY_EXISTS") }
            }

        mvc
            .patch(PROFILE) {
                header(HttpHeaders.AUTHORIZATION, headers)
                contentType = MediaType.APPLICATION_JSON
                content = """{"nickname":"한가한 토끼"}"""
            }.andExpect {
                status { isOk() }
                jsonPath("$.result.nickname") { value("한가한 토끼") }
                jsonPath("$.result.hourlyRateKrw") { value(12000) }
                jsonPath("$.result.avatarId") { value(first.path("avatarId").asString()) }
                jsonPath("$.result.createdAt") { value(createdAt) }
            }

        mvc
            .patch(PROFILE) {
                header(HttpHeaders.AUTHORIZATION, headers)
                contentType = MediaType.APPLICATION_JSON
                content = """{"hourlyRateKrw":15000,"avatarId":"default"}"""
            }.andExpect {
                status { isOk() }
                jsonPath("$.result.hourlyRateKrw") { value(15000) }
                jsonPath("$.result.avatarId") { value("default") }
                jsonPath("$.result.nickname") { value("한가한 토끼") }
            }

        mvc.get(PROFILE) { header(HttpHeaders.AUTHORIZATION, "Bearer $refreshed") }.andExpect {
            status { isOk() }
            jsonPath("$.result.accountId") { value(first.path("accountId").asLong()) }
            jsonPath("$.result.nickname") { value("한가한 토끼") }
            jsonPath("$.result.hourlyRateKrw") { value(15000) }
            jsonPath("$.result.createdAt") { value(createdAt) }
            jsonPath("$.result.avatarUrl") { value(first.path("avatarUrl").asString()) }
        }

        val other = login(secondCode)
        mvc.get(PROFILE) { header(HttpHeaders.AUTHORIZATION, "Bearer $other") }.andExpect {
            status { isNotFound() }
        }
        mvc
            .post(PROFILE) {
                header(HttpHeaders.AUTHORIZATION, "Bearer $other")
                contentType = MediaType.APPLICATION_JSON
                content = """{"hourlyRateKrw":12000}"""
            }.andExpect {
                status { isCreated() }
                jsonPath("$.result.avatarId") { value("default") }
                jsonPath("$.result.avatarUrl") { value(first.path("avatarUrl").asString()) }
            }

        val newCode = UUID.randomUUID().toString()
        saveTemporaryAccount("first", newCode)
        val rotated = login(newCode)
        mvc.get(PROFILE) { header(HttpHeaders.AUTHORIZATION, "Bearer $rotated") }.andExpect {
            status { isOk() }
            jsonPath("$.result.accountId") { value(first.path("accountId").asLong()) }
            jsonPath("$.result.hourlyRateKrw") { value(15000) }
        }
        mvc
            .post(LOGIN) {
                contentType = MediaType.APPLICATION_JSON
                content = """{"code":"$firstCode"}"""
            }.andExpect {
                status { isUnauthorized() }
                jsonPath("$.code") { value("AUTH_INVALID_TEMP_CODE") }
            }
    }

    @Test
    fun `잘못된 토큰과 시크릿이 포함된 입력을 거절한다`() {
        mvc.get(PROFILE).andExpect {
            status { isUnauthorized() }
            header { string(HttpHeaders.WWW_AUTHENTICATE, "Bearer") }
            jsonPath("$.code") { value("AUTH_UNAUTHENTICATED") }
        }

        val accepted = mvc.get(PROFILE) { header(HttpHeaders.AUTHORIZATION, "Bearer ${signedToken()}") }.andReturn()
        assertNotEquals(401, accepted.response.status)

        val (header, payload, signature) = signedToken().split('.')
        val invalidSignature = (if (signature.startsWith('A')) "B" else "A") + signature.drop(1)
        val invalidTokens =
            listOf(
                "$header.$payload.$invalidSignature",
                signedToken(expiresAt = Instant.now().minusSeconds(60)),
                signedToken(issuer = "team2-server-dev"),
                signedToken(subject = "not-an-account"),
                signedToken(expiresAt = null),
                signedToken(type = null),
                signedToken(type = "refresh"),
            )
        invalidTokens.forEach { token ->
            val response =
                mvc
                    .get(PROFILE) { header(HttpHeaders.AUTHORIZATION, "Bearer $token") }
                    .andExpect {
                        status { isUnauthorized() }
                        header { string(HttpHeaders.WWW_AUTHENTICATE, "Bearer") }
                        jsonPath("$.code") { value("AUTH_UNAUTHENTICATED") }
                    }.andReturn()
                    .response.contentAsString
            assertFalse(response.contains(token))
        }

        val invalidCode = "wrong-$firstCode"
        val denied =
            mvc
                .post(LOGIN) {
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"code":"$invalidCode"}"""
                }.andExpect {
                    status { isUnauthorized() }
                    jsonPath("$.code") { value("AUTH_INVALID_TEMP_CODE") }
                }.andReturn()
                .response.contentAsString
        assertFalse(denied.contains(invalidCode))

        val malformed =
            mvc
                .post(LOGIN) {
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"code":{"secret":"$invalidCode"}}"""
                }.andExpect {
                    status { isBadRequest() }
                }.andReturn()
                .response.contentAsString
        assertFalse(malformed.contains(invalidCode))
    }

    @Test
    fun `중복 프로필 생성과 잘못된 수정이 값을 덮어쓰지 않는다`() {
        val code = UUID.randomUUID().toString()
        saveTemporaryAccount("concurrent", code)
        val ready = CountDownLatch(2)
        val begin = CountDownLatch(1)

        val attempts =
            Executors.newFixedThreadPool(2).use { executor ->
                val jobs =
                    (1..2).map {
                        executor.submit<Pair<Int, String>> {
                            ready.countDown()
                            check(begin.await(5, TimeUnit.SECONDS))
                            val token = login(code)
                            val result =
                                mvc
                                    .post(PROFILE) {
                                        header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                                        contentType = MediaType.APPLICATION_JSON
                                        content = """{"hourlyRateKrw":5000000}"""
                                    }.andReturn()
                                    .response
                            result.status to result.contentAsString
                        }
                    }
                check(ready.await(5, TimeUnit.SECONDS))
                begin.countDown()
                jobs.map { it.get(15, TimeUnit.SECONDS) }
            }
        assertEquals(listOf(200, 201), attempts.map { it.first }.sorted())
        val profile = mapper.readTree(attempts.first().second).path("result")
        assertEquals(profile, mapper.readTree(attempts.last().second).path("result"))

        val token = login(code)
        val invalidChanges =
            listOf(
                "{}",
                """{"nickname":null,"hourlyRateKrw":10}""",
                """{"hourlyRateKrw":5000001}""",
                """{"hourlyRateKrw":0}""",
                """{"hourlyRateKrw":15.5}""",
                """{"nickname":"                    "}""",
                """{"nickname":"${"가".repeat(21)}"}""",
                """{"avatarId":"not-in-catalog","hourlyRateKrw":1000}""",
            )
        invalidChanges.forEach { body ->
            mvc
                .patch(PROFILE) {
                    header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                    contentType = MediaType.APPLICATION_JSON
                    content = body
                }.andExpect {
                    status { isBadRequest() }
                }
        }

        val current =
            mvc
                .get(PROFILE) { header(HttpHeaders.AUTHORIZATION, "Bearer $token") }
                .andReturn()
                .response.contentAsString
        assertEquals(profile, mapper.readTree(current).path("result"))
    }

    private fun saveTemporaryAccount(
        alias: String,
        code: String,
    ) {
        val codeHash = MessageDigest.getInstance("SHA-256").digest(code.toByteArray()).toHexString()
        jdbc
            .sql(
                """
                INSERT INTO member_accounts (login_issuer, login_subject, temporary_code_hash, created_at, updated_at)
                VALUES ('temporary', :alias, :codeHash, CURRENT_TIMESTAMP AT TIME ZONE 'UTC',
                        CURRENT_TIMESTAMP AT TIME ZONE 'UTC')
                ON CONFLICT (login_issuer, login_subject) DO UPDATE
                SET temporary_code_hash = EXCLUDED.temporary_code_hash, updated_at = EXCLUDED.updated_at
                """,
            ).param("alias", alias)
            .param("codeHash", codeHash)
            .update()
    }

    private fun login(code: String): String {
        val before = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val body =
            mvc
                .post(LOGIN) {
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"code":"$code"}"""
                }.andExpect {
                    status { isOk() }
                    header { string(HttpHeaders.CACHE_CONTROL, "no-store") }
                    jsonPath("$.result.tokenType") { value("Bearer") }
                }.andReturn()
                .response.contentAsString
        val result = mapper.readTree(body).path("result")
        val expiresAt = Instant.parse(result.path("expiresAt").asString())
        assertTrue(expiresAt >= before.plus(Duration.ofDays(7)))
        assertTrue(expiresAt <= Instant.now().plus(Duration.ofDays(7)))
        return result.path("accessToken").asString()
    }

    private fun signedToken(
        subject: String = "1",
        issuer: String = "team2-server-prod",
        expiresAt: Instant? = Instant.now().plusSeconds(600),
        type: String? = "access",
    ): String {
        val claims =
            JwtClaimsSet
                .builder()
                .subject(subject)
                .issuer(issuer)
        expiresAt?.let(claims::expiresAt)
        type?.let { claims.claim("type", it) }
        val header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build()
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).tokenValue
    }

    companion object {
        private const val LOGIN = "/api/v1/auth/temporary-login"
        private const val PROFILE = "/api/v1/me/profile"

        private val firstCode = UUID.randomUUID().toString()
        private val secondCode = UUID.randomUUID().toString()
    }
}
