package com.depromeet.team2.auth

import com.depromeet.team2.TEST_KAKAO_ADMIN_KEY
import com.depromeet.team2.TEST_KAKAO_APP_ID
import com.depromeet.team2.TestAuthConfiguration
import com.depromeet.team2.TestcontainersConfiguration
import com.depromeet.team2.auth.client.KakaoAccessTokenInfo
import com.depromeet.team2.auth.client.KakaoApiClient
import com.depromeet.team2.auth.client.KakaoUnlinkResponse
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
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.post
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.ResourceAccessException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest(properties = ["APP_DEPLOYMENT_ENV=prod"])
@AutoConfigureMockMvc
@Import(TestAuthConfiguration::class, TestcontainersConfiguration::class, WithdrawalFlowTest.RecordingKakao::class)
class WithdrawalFlowTest {
    @Autowired
    private lateinit var mvc: MockMvc

    @Autowired
    private lateinit var mapper: ObjectMapper

    @Autowired
    private lateinit var jdbc: JdbcClient

    @BeforeEach
    fun clearCalls() = unlinkCalls.clear()

    @Test
    fun `탈퇴하면 카카오 연결을 끊고 계정과 모든 데이터를 지우며 토큰도 무효가 된다`() {
        val kakaoId = newKakaoId()
        val login = kakaoLogin(kakaoId)
        val access = login.path("accessToken").asString()
        val refresh = login.path("refreshToken").asString()
        val accountId = accountIdOf(kakaoId)
        mvc
            .post(PROFILE) {
                header(HttpHeaders.AUTHORIZATION, "Bearer $access")
                contentType = MediaType.APPLICATION_JSON
                content = """{"hourlyRateKrw":12000}"""
            }.andExpect { status { isCreated() } }

        withdraw(access).andExpect {
            status { isOk() }
            jsonPath("$.code") { value("OK") }
        }

        assertEquals(listOf(UnlinkCall("KakaoAK $TEST_KAKAO_ADMIN_KEY", "user_id", kakaoId)), unlinkCalls.toList())
        assertEquals(0, count("member_accounts", accountId))
        assertEquals(0, count("member_profiles", accountId))
        assertEquals(0, count("refresh_tokens", accountId))
        mvc
            .post(REISSUE) {
                contentType = MediaType.APPLICATION_JSON
                content = """{"refreshToken":"$refresh"}"""
            }.andExpect { status { isUnauthorized() } }

        assertTrue(!kakaoLogin(kakaoId).path("hasProfile").asBoolean())
        assertTrue(accountIdOf(kakaoId) != accountId)
    }

    @Test
    fun `이미 카카오 연결이 끊긴 사용자도 탈퇴되고, 이미 탈퇴한 계정의 재요청도 성공한다`() {
        val kakaoId = ALREADY_UNLINKED_ID
        jdbc
            .sql(
                "DELETE FROM member_accounts WHERE login_issuer = 'kakao' AND login_subject = :s",
            ).param("s", "$kakaoId")
            .update()
        val access = kakaoLogin(kakaoId).path("accessToken").asString()

        withdraw(access).andExpect { status { isOk() } }
        assertEquals(
            0,
            jdbc
                .sql(
                    "SELECT count(*) FROM member_accounts WHERE login_subject = :s",
                ).param("s", "$kakaoId")
                .query(Int::class.java)
                .single(),
        )

        withdraw(access).andExpect { status { isOk() } }
        assertEquals(1, unlinkCalls.size)
    }

    @Test
    fun `카카오 연결 끊기에 실패하면 탈퇴하지 않고 502 를 준다`() {
        listOf(KAKAO_DOWN_ID, INVALID_ADMIN_KEY_ID, MISMATCHED_ID).forEach { kakaoId ->
            jdbc
                .sql(
                    "DELETE FROM member_accounts WHERE login_issuer = 'kakao' AND login_subject = :s",
                ).param("s", "$kakaoId")
                .update()
            val access = kakaoLogin(kakaoId).path("accessToken").asString()
            val accountId = accountIdOf(kakaoId)

            withdraw(access).andExpect {
                status { isBadGateway() }
                jsonPath("$.code") { value("AUTH_KAKAO_UNLINK_FAILED") }
            }
            assertEquals(1, count("member_accounts", accountId))
        }
    }

    @Test
    fun `access token 없이는 탈퇴할 수 없다`() {
        mvc.delete(ME).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("AUTH_UNAUTHENTICATED") }
        }
    }

    private fun withdraw(access: String) = mvc.delete(ME) { header(HttpHeaders.AUTHORIZATION, "Bearer $access") }

    private fun kakaoLogin(kakaoId: Long): JsonNode =
        mapper
            .readTree(
                mvc
                    .post(KAKAO_LOGIN) {
                        contentType = MediaType.APPLICATION_JSON
                        content = """{"kakaoAccessToken":"valid-$kakaoId"}"""
                    }.andExpect { status { isOk() } }
                    .andReturn()
                    .response.contentAsString,
            ).path("result")

    private fun accountIdOf(kakaoId: Long): Long =
        jdbc
            .sql("SELECT id FROM member_accounts WHERE login_issuer = 'kakao' AND login_subject = :s")
            .param("s", kakaoId.toString())
            .query(Long::class.java)
            .single()

    private fun count(
        table: String,
        accountId: Long,
    ): Int {
        val column = if (table == "member_accounts") "id" else "account_id"
        return jdbc
            .sql("SELECT count(*) FROM $table WHERE $column = :id")
            .param("id", accountId)
            .query(Int::class.java)
            .single()
    }

    private fun newKakaoId() = Random.nextLong(1_000_000, Long.MAX_VALUE)

    data class UnlinkCall(
        val authorization: String,
        val targetIdType: String,
        val targetId: Long,
    )

    @TestConfiguration(proxyBeanMethods = false)
    class RecordingKakao {
        @Bean
        @Primary
        fun recordingKakaoApiClient(): KakaoApiClient =
            object : KakaoApiClient {
                override fun getAccessTokenInfo(authorization: String) =
                    KakaoAccessTokenInfo(authorization.removePrefix("Bearer valid-").toLong(), TEST_KAKAO_APP_ID)

                override fun unlink(
                    authorization: String,
                    targetIdType: String,
                    targetId: Long,
                ): KakaoUnlinkResponse {
                    unlinkCalls.add(UnlinkCall(authorization, targetIdType, targetId))
                    when (targetId) {
                        ALREADY_UNLINKED_ID -> throw kakaoError(HttpStatus.BAD_REQUEST, -101)
                        INVALID_ADMIN_KEY_ID -> throw kakaoError(HttpStatus.UNAUTHORIZED, -401)
                        MISMATCHED_ID -> return KakaoUnlinkResponse(targetId + 1)
                        KAKAO_DOWN_ID -> throw ResourceAccessException("Read timed out")
                    }
                    return KakaoUnlinkResponse(targetId)
                }
            }
    }

    companion object {
        private val unlinkCalls = ConcurrentLinkedQueue<UnlinkCall>()

        private const val ALREADY_UNLINKED_ID = 101L
        private const val INVALID_ADMIN_KEY_ID = 401L
        private const val KAKAO_DOWN_ID = 503L
        private const val MISMATCHED_ID = 777L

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

        private const val KAKAO_LOGIN = "/api/v1/auth/login/kakao"
        private const val REISSUE = "/api/v1/auth/reissue"
        private const val PROFILE = "/api/v1/me/profile"
        private const val ME = "/api/v1/me"
    }
}
