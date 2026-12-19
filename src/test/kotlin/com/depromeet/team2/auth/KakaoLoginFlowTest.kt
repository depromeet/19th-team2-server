package com.depromeet.team2.auth

import com.depromeet.team2.TEST_KAKAO_APP_ID
import com.depromeet.team2.TestAuthConfiguration
import com.depromeet.team2.TestcontainersConfiguration
import com.depromeet.team2.auth.client.KakaoAccessTokenInfo
import com.depromeet.team2.auth.client.KakaoApiClient
import com.depromeet.team2.auth.client.KakaoUnlinkResponse
import com.depromeet.team2.auth.config.AuthProperties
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
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.ResourceAccessException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@SpringBootTest(properties = ["APP_DEPLOYMENT_ENV=prod"])
@AutoConfigureMockMvc
@Import(TestAuthConfiguration::class, TestcontainersConfiguration::class, KakaoLoginFlowTest.FakeKakao::class)
class KakaoLoginFlowTest {
    @Autowired
    private lateinit var mvc: MockMvc

    @Autowired
    private lateinit var mapper: ObjectMapper

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var encoder: JwtEncoder

    @Autowired
    private lateinit var authProperties: AuthProperties

    @Test
    fun `처음 로그인하면 계정을 만들고, 프로필을 만든 뒤 다시 로그인하면 같은 계정으로 hasProfile 이 true 다`() {
        val kakaoId = newKakaoId()

        val first = kakaoLogin(validToken(kakaoId))
        assertFalse(first.path("hasProfile").asBoolean())
        assertEquals(1, accountCount(kakaoId))
        val access = first.path("accessToken").asString()
        val expiresAt = Instant.parse(first.path("accessTokenExpiresAt").asString())
        assertTrue(expiresAt <= Instant.now().plus(Duration.ofHours(1)))

        mvc.get(PROFILE) { header(HttpHeaders.AUTHORIZATION, "Bearer $access") }.andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("MEMBER_PROFILE_NOT_FOUND") }
        }
        mvc
            .post(PROFILE) {
                header(HttpHeaders.AUTHORIZATION, "Bearer $access")
                contentType = MediaType.APPLICATION_JSON
                content = """{"hourlyRateKrw":12000}"""
            }.andExpect { status { isCreated() } }

        val second = kakaoLogin(validToken(kakaoId))
        assertTrue(second.path("hasProfile").asBoolean())
        assertEquals(1, accountCount(kakaoId))
        assertEquals(subjectOf(access), subjectOf(second.path("accessToken").asString()))
        assertNotEquals(first.path("refreshToken").asString(), second.path("refreshToken").asString())
    }

    @Test
    fun `같은 카카오 계정으로 동시에 처음 로그인해도 계정은 하나만 생긴다`() {
        val kakaoId = newKakaoId()
        val ready = CountDownLatch(2)
        val begin = CountDownLatch(1)

        val subjects =
            Executors.newFixedThreadPool(2).use { executor ->
                val jobs =
                    (1..2).map {
                        executor.submit<String> {
                            ready.countDown()
                            check(begin.await(5, TimeUnit.SECONDS))
                            subjectOf(kakaoLogin(validToken(kakaoId)).path("accessToken").asString())
                        }
                    }
                check(ready.await(5, TimeUnit.SECONDS))
                begin.countDown()
                jobs.map { it.get(15, TimeUnit.SECONDS) }
            }

        assertEquals(1, subjects.toSet().size)
        assertEquals(1, accountCount(kakaoId))
    }

    @Test
    fun `refresh token 은 재발급하면 교체되고, 로그아웃하면 더 쓸 수 없다`() {
        val login = kakaoLogin(validToken(newKakaoId()))
        val oldRefresh = login.path("refreshToken").asString()

        val reissued = reissue(oldRefresh).andExpect { status { isOk() } }.result()
        val newRefresh = reissued.path("refreshToken").asString()
        assertNotEquals(oldRefresh, newRefresh)
        assertEquals(claimsOf(oldRefresh).path("sid").asString(), claimsOf(newRefresh).path("sid").asString())
        assertEquals(
            subjectOf(login.path("accessToken").asString()),
            subjectOf(reissued.path("accessToken").asString()),
        )

        reissue(oldRefresh).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTH_INVALID_REFRESH_TOKEN") }
        }

        repeat(2) {
            mvc
                .post(LOGOUT) {
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"refreshToken":"$newRefresh"}"""
                }.andExpect { status { isOk() } }
        }
        reissue(newRefresh).andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `access · refresh token 은 type 클레임으로 구분되고 서로 바꿔 쓸 수 없다`() {
        val login = kakaoLogin(validToken(newKakaoId()))
        val access = login.path("accessToken").asString()
        val refresh = login.path("refreshToken").asString()
        val refreshClaims = claimsOf(refresh)
        assertEquals(subjectOf(access), refreshClaims.path("sub").asString())
        assertEquals("refresh", refreshClaims.path("type").asString())
        assertTrue(refreshClaims.path("sid").asString().isNotBlank())
        assertTrue(refreshClaims.path("jti").asString().isNotBlank())
        assertEquals("access", claimsOf(access).path("type").asString())

        mvc.get(PROFILE) { header(HttpHeaders.AUTHORIZATION, "Bearer $refresh") }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTH_UNAUTHENTICATED") }
        }
        reissue(access).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTH_INVALID_REFRESH_TOKEN") }
        }
    }

    @Test
    fun `서명이 맞아도 만료됐거나 DB 에 없는 refresh token 은 재발급하지 않는다`() {
        val accountId = subjectOf(kakaoLogin(validToken(newKakaoId())).path("accessToken").asString()).toLong()

        // DB 에는 아직 유효하다고 저장돼 있어도 JWT 가 만료됐으면 거절
        val expired = refreshJwt(accountId, expiresAt = Instant.now().minusSeconds(60))
        saveRefreshToken(accountId, expired, Instant.now().plus(Duration.ofDays(1)))
        reissue(expired).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTH_INVALID_REFRESH_TOKEN") }
        }

        // 서명 · 만료는 맞지만 서버가 발급(저장)한 적 없는 토큰도 거절
        reissue(refreshJwt(accountId, expiresAt = Instant.now().plus(Duration.ofDays(1)))).andExpect {
            status { isUnauthorized() }
        }

        // 위 두 경우가 발급자 · 서명 불일치로 거절된 게 아님을 확인: 같은 방식으로 만들어 저장한 유효한 토큰은 통과
        val valid = refreshJwt(accountId, expiresAt = Instant.now().plus(Duration.ofDays(1)))
        saveRefreshToken(accountId, valid, Instant.now().plus(Duration.ofDays(1)))
        reissue(valid).andExpect { status { isOk() } }

        // 위조 서명: DB 에 등록돼 있어도 서명이 틀리면 거절
        val (header, payload, signature) = refreshJwt(accountId, Instant.now().plusSeconds(600)).split('.')
        val forged = "$header.$payload." + (if (signature.startsWith('A')) "B" else "A") + signature.drop(1)
        saveRefreshToken(accountId, forged, Instant.now().plus(Duration.ofDays(1)))
        reissue(forged).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTH_INVALID_REFRESH_TOKEN") }
        }
    }

    @Test
    fun `재발급 후 예전 토큰으로 로그아웃해도 그 세션의 교체 토큰까지 무효가 되고, 다른 기기 세션은 유지된다`() {
        val kakaoId = newKakaoId()
        val phone = kakaoLogin(validToken(kakaoId)).path("refreshToken").asString()
        val tablet = kakaoLogin(validToken(kakaoId)).path("refreshToken").asString()
        assertNotEquals(claimsOf(phone).path("sid").asString(), claimsOf(tablet).path("sid").asString())

        // 재발급이 먼저 끝나고, 응답을 받기 전에 보낸 예전 토큰의 로그아웃이 뒤이어 처리된 경우
        val rotated =
            reissue(phone)
                .andExpect { status { isOk() } }
                .result()
                .path("refreshToken")
                .asString()
        logout(phone).andExpect { status { isOk() } }

        reissue(rotated).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTH_INVALID_REFRESH_TOKEN") }
        }
        reissue(tablet).andExpect { status { isOk() } }
    }

    @Test
    fun `같은 세션의 재발급과 로그아웃이 동시에 와도 로그아웃 뒤에 살아남는 토큰이 없다`() {
        repeat(5) {
            val refresh = kakaoLogin(validToken(newKakaoId())).path("refreshToken").asString()
            val ready = CountDownLatch(2)
            val begin = CountDownLatch(1)

            val (reissueResult, _) =
                Executors.newFixedThreadPool(2).use { executor ->
                    val reissueJob =
                        executor.submit<org.springframework.mock.web.MockHttpServletResponse> {
                            ready.countDown()
                            check(begin.await(5, TimeUnit.SECONDS))
                            reissue(refresh).andReturn().response
                        }
                    val logoutJob =
                        executor.submit<Int> {
                            ready.countDown()
                            check(begin.await(5, TimeUnit.SECONDS))
                            logout(refresh).andReturn().response.status
                        }
                    check(ready.await(5, TimeUnit.SECONDS))
                    begin.countDown()
                    reissueJob.get(15, TimeUnit.SECONDS) to logoutJob.get(15, TimeUnit.SECONDS)
                }

            if (reissueResult.status == 200) {
                val rotated =
                    mapper
                        .readTree(
                            reissueResult.contentAsString,
                        ).path("result")
                        .path("refreshToken")
                        .asString()
                reissue(rotated).andExpect { status { isUnauthorized() } }
            }
            reissue(refresh).andExpect { status { isUnauthorized() } }
        }
    }

    @Test
    fun `동시에 같은 refresh token 으로 재발급하면 하나만 성공한다`() {
        val refresh = kakaoLogin(validToken(newKakaoId())).path("refreshToken").asString()
        val ready = CountDownLatch(2)
        val begin = CountDownLatch(1)

        val statuses =
            Executors.newFixedThreadPool(2).use { executor ->
                val jobs =
                    (1..2).map {
                        executor.submit<Int> {
                            ready.countDown()
                            check(begin.await(5, TimeUnit.SECONDS))
                            reissue(refresh).andReturn().response.status
                        }
                    }
                check(ready.await(5, TimeUnit.SECONDS))
                begin.countDown()
                jobs.map { it.get(15, TimeUnit.SECONDS) }
            }

        assertEquals(listOf(200, 401), statuses.sorted())
    }

    @Test
    fun `카카오 토큰이 유효하지 않거나 다른 앱 토큰이면 401, 카카오 장애면 502 를 주고 계정을 만들지 않는다`() {
        val rejected =
            mapOf(
                EXPIRED_TOKEN to "AUTH_KAKAO_INVALID_TOKEN",
                "bad-format" to "AUTH_KAKAO_INVALID_TOKEN",
                OTHER_APP_TOKEN to "AUTH_KAKAO_APP_MISMATCH",
            )
        rejected.forEach { (token, code) ->
            loginRequest(token).andExpect {
                status { isUnauthorized() }
                jsonPath("$.code") { value(code) }
            }
        }
        val unavailable =
            listOf(KAKAO_DOWN_TOKEN, KAKAO_TIMEOUT_TOKEN, "kakao-internal", "kakao-maintenance", "kakao-quota")
        unavailable.forEach { token ->
            loginRequest(token).andExpect {
                status { isBadGateway() }
                jsonPath("$.code") { value("AUTH_KAKAO_UNAVAILABLE") }
            }
        }
        assertEquals(0, accountCount(OTHER_APP_KAKAO_ID))

        listOf(
            """{}""",
            """{"kakaoAccessToken":""}""",
            """{"kakaoAccessToken":123}""",
            """{"kakaoAccessToken":null}""",
            """{"accessToken":"${validToken(newKakaoId())}"}""",
        ).forEach {
            mvc
                .post(KAKAO_LOGIN) {
                    contentType = MediaType.APPLICATION_JSON
                    content = it
                }.andExpect { status { isBadRequest() } }
        }
    }

    @Test
    fun `로그인 · 재발급은 만료된 access token 이 헤더에 남아 있어도 동작한다`() {
        val login =
            mvc
                .post(KAKAO_LOGIN) {
                    header(HttpHeaders.AUTHORIZATION, "Bearer expired.or.invalid")
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"kakaoAccessToken":"${validToken(newKakaoId())}"}"""
                }.andExpect { status { isOk() } }
                .result()
        val refresh = login.path("refreshToken").asString()

        val reissued =
            mvc
                .post(REISSUE) {
                    header(HttpHeaders.AUTHORIZATION, "Bearer expired.or.invalid")
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"refreshToken":"$refresh"}"""
                }.andExpect { status { isOk() } }
                .result()
        assertNotEquals(refresh, reissued.path("refreshToken").asString())
    }

    private fun kakaoLogin(token: String): JsonNode =
        loginRequest(token)
            .andExpect {
                status { isOk() }
                header { string(HttpHeaders.CACHE_CONTROL, "no-store") }
                jsonPath("$.result.tokenType") { value("Bearer") }
            }.result()

    private fun loginRequest(token: String) =
        mvc.post(KAKAO_LOGIN) {
            contentType = MediaType.APPLICATION_JSON
            content = """{"kakaoAccessToken":"$token"}"""
        }

    private fun logout(refreshToken: String) =
        mvc.post(LOGOUT) {
            contentType = MediaType.APPLICATION_JSON
            content = """{"refreshToken":"$refreshToken"}"""
        }

    private fun reissue(refreshToken: String) =
        mvc.post(REISSUE) {
            contentType = MediaType.APPLICATION_JSON
            content = """{"refreshToken":"$refreshToken"}"""
        }

    private fun org.springframework.test.web.servlet.ResultActionsDsl.result(): JsonNode =
        mapper.readTree(andReturn().response.contentAsString).path("result")

    private fun claimsOf(jwt: String): JsonNode = mapper.readTree(Base64.getUrlDecoder().decode(jwt.split('.')[1]))

    private fun subjectOf(jwt: String): String = claimsOf(jwt).path("sub").asString()

    private fun refreshJwt(
        accountId: Long,
        expiresAt: Instant,
        sessionId: UUID = TEST_SESSION_ID,
    ): String {
        val claims =
            JwtClaimsSet
                .builder()
                .subject(accountId.toString())
                .issuer(authProperties.issuer)
                .id(UUID.randomUUID().toString())
                .claim("type", "refresh")
                .claim("sid", sessionId.toString())
                .expiresAt(expiresAt)
                .build()
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).tokenValue
    }

    private fun saveRefreshToken(
        accountId: Long,
        token: String,
        expiresAt: Instant,
        sessionId: UUID = TEST_SESSION_ID,
    ) {
        jdbc
            .sql(
                """
                INSERT INTO refresh_tokens (account_id, session_id, token_hash, expires_at, created_at, updated_at)
                VALUES (:accountId, :sessionId, :hash, :expiresAt, now(), now())
                """,
            ).param("accountId", accountId)
            .param("sessionId", sessionId)
            .param("hash", sha256(token))
            .param("expiresAt", OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC))
            .update()
    }

    private fun accountCount(kakaoId: Long): Int =
        jdbc
            .sql("SELECT count(*) FROM member_accounts WHERE login_issuer = 'kakao' AND login_subject = :subject")
            .param("subject", kakaoId.toString())
            .query(Int::class.java)
            .single()

    private fun sha256(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).toHexString()

    private fun newKakaoId() = Random.nextLong(1, Long.MAX_VALUE)

    private fun validToken(kakaoId: Long) = "valid-$kakaoId"

    /** 토큰 문자열로 카카오 응답을 흉내 낸다. */
    @TestConfiguration(proxyBeanMethods = false)
    class FakeKakao {
        @Bean
        @Primary
        fun fakeKakaoApiClient(): KakaoApiClient =
            object : KakaoApiClient {
                override fun getAccessTokenInfo(authorization: String): KakaoAccessTokenInfo? {
                    val token = authorization.removePrefix("Bearer ")
                    return when {
                        token.startsWith(
                            "valid-",
                        ) -> KakaoAccessTokenInfo(token.removePrefix("valid-").toLong(), TEST_KAKAO_APP_ID)

                        token == OTHER_APP_TOKEN -> KakaoAccessTokenInfo(OTHER_APP_KAKAO_ID, TEST_KAKAO_APP_ID + 1)

                        token == KAKAO_DOWN_TOKEN -> throw HttpServerErrorException.create(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "Service Unavailable",
                            HttpHeaders(),
                            ByteArray(0),
                            null,
                        )

                        token == KAKAO_TIMEOUT_TOKEN -> throw ResourceAccessException("Read timed out")

                        token == "empty-body" -> null

                        token == "no-id" -> KakaoAccessTokenInfo(null, TEST_KAKAO_APP_ID)

                        token in KAKAO_400_CODES -> throw kakaoError(
                            HttpStatus.BAD_REQUEST,
                            KAKAO_400_CODES.getValue(token),
                        )

                        else -> throw kakaoError(HttpStatus.UNAUTHORIZED, -401)
                    }
                }

                override fun unlink(
                    authorization: String,
                    targetIdType: String,
                    targetId: Long,
                ) = KakaoUnlinkResponse(targetId)
            }
    }

    companion object {
        /** 카카오 에러 응답 `{"code": ..., "msg": ...}` 를 실제 RestClient 처럼 본문에 담아 던진다. */
        private fun kakaoError(
            status: HttpStatus,
            code: Int,
        ) = HttpClientErrorException.create(
            status,
            status.reasonPhrase,
            HttpHeaders(),
            """{"code":$code,"msg":"error"}""".toByteArray(),
            Charsets.UTF_8,
        )

        /** HTTP 400 으로 오는 카카오 에러: -2 는 토큰 형식 오류, -1 · -7 · -10 은 카카오 쪽 일시 문제 */
        private val KAKAO_400_CODES =
            mapOf("bad-format" to -2, "kakao-internal" to -1, "kakao-maintenance" to -7, "kakao-quota" to -10)

        private val TEST_SESSION_ID: UUID = UUID.fromString("00000000-0000-4000-8000-000000000001")

        private const val KAKAO_LOGIN = "/api/v1/auth/login/kakao"
        private const val REISSUE = "/api/v1/auth/reissue"
        private const val LOGOUT = "/api/v1/auth/logout"
        private const val PROFILE = "/api/v1/me/profile"

        private const val EXPIRED_TOKEN = "expired"
        private const val OTHER_APP_TOKEN = "other-app"
        private const val KAKAO_DOWN_TOKEN = "kakao-down"
        private const val KAKAO_TIMEOUT_TOKEN = "kakao-timeout"
        private const val OTHER_APP_KAKAO_ID = 777L
    }
}
