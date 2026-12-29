package com.depromeet.team2.global.logging

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.depromeet.team2.TestAuthConfiguration
import com.depromeet.team2.TestcontainersConfiguration
import com.depromeet.team2.auth.config.SecurityConfiguration
import com.depromeet.team2.global.exception.GlobalExceptionHandler
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import tools.jackson.databind.ObjectMapper
import java.security.MessageDigest
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest(properties = ["APP_DEPLOYMENT_ENV=prod"])
@AutoConfigureMockMvc
@Import(TestAuthConfiguration::class, TestcontainersConfiguration::class)
class MdcContextFlowTest {
    @Autowired
    private lateinit var mvc: MockMvc

    @Autowired
    private lateinit var mapper: ObjectMapper

    @Autowired
    private lateinit var jdbc: JdbcClient

    private val loggers =
        listOf(GlobalExceptionHandler::class.java, SecurityConfiguration::class.java)
            .map { LoggerFactory.getLogger(it) as Logger }
    private val events = ListAppender<ILoggingEvent>()

    @BeforeEach
    fun attach() {
        events.start()
        loggers.forEach { it.addAppender(events) }
    }

    @AfterEach
    fun detach() {
        loggers.forEach { it.detachAppender(events) }
    }

    @Test
    fun `앱이 보낸 traceparent 의 trace 를 이어 쓰고, 인증된 요청의 로그에 상관키가 붙었다가 요청이 끝나면 지워진다`() {
        val (accountId, token) = temporaryLogin()

        val response =
            mvc
                .get("/api/v1/me/mission-settings") {
                    header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                    header("traceparent", "00-$APP_TRACE_ID-b7ad6b7169203331-01")
                }.andReturn()
                .response

        assertTrue(response.status in 400..499, response.contentAsString)
        assertEquals(APP_TRACE_ID, response.getHeader(MdcContextFilter.TRACE_ID_HEADER))
        val mdc = events.list.single().mdcPropertyMap
        assertEquals(APP_TRACE_ID, mdc[MdcKeys.TRACE_ID])
        assertTrue(mdc["spanId"].orEmpty().matches(Regex("[0-9a-f]{16}")))
        assertEquals("/api/v1/me/mission-settings", mdc[MdcKeys.ENDPOINT])
        assertEquals("GET", mdc[MdcKeys.HTTP_METHOD])
        assertEquals(accountId.toString(), mdc[MdcKeys.USER_ID])
        assertNull(MDC.getCopyOfContextMap()?.takeIf { it.isNotEmpty() })
    }

    @Test
    fun `trace 헤더가 없으면 새 OTel traceId 를 응답 헤더와 로그에 같이 쓰고, 인증 전 요청에는 userId 가 없다`() {
        val response =
            mvc
                .post("/api/v1/auth/temporary-login") {
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"code":"${UUID.randomUUID()}"}"""
                }.andReturn()
                .response

        val traceId = response.getHeader(MdcContextFilter.TRACE_ID_HEADER).orEmpty()
        assertTrue(Regex("[0-9a-f]{32}").matches(traceId), traceId)
        val mdc = events.list.single().mdcPropertyMap
        assertEquals(traceId, mdc[MdcKeys.TRACE_ID])
        assertNull(mdc[MdcKeys.USER_ID])
    }

    @Test
    fun `만료 · 위조 토큰으로 보안 필터에서 거절된 요청도 traceId 와 함께 WARN 을 한 번 남긴다`() {
        val response =
            mvc
                .get("/api/v1/me/profile") {
                    header(HttpHeaders.AUTHORIZATION, "Bearer forged.token.value")
                }.andReturn()
                .response

        assertEquals(401, response.status)
        val event = events.list.single()
        assertEquals("WARN", event.level.toString())
        assertEquals(SecurityConfiguration::class.java.name, event.loggerName)
        assertEquals(response.getHeader(MdcContextFilter.TRACE_ID_HEADER), event.mdcPropertyMap[MdcKeys.TRACE_ID])
        assertNull(event.mdcPropertyMap[MdcKeys.USER_ID])
        assertFalse(event.formattedMessage.contains("forged.token.value"))
    }

    private fun temporaryLogin(): Pair<Long, String> {
        val alias = UUID.randomUUID().toString()
        val code = UUID.randomUUID().toString()
        val hash = MessageDigest.getInstance("SHA-256").digest(code.toByteArray()).toHexString()
        val accountId =
            jdbc
                .sql(
                    """
                    INSERT INTO member_accounts (login_issuer, login_subject, temporary_code_hash, created_at, updated_at)
                    VALUES ('temporary', :alias, :hash, now(), now())
                    RETURNING id
                    """,
                ).param("alias", alias)
                .param("hash", hash)
                .query(Long::class.java)
                .single()
        val body =
            mvc
                .post("/api/v1/auth/temporary-login") {
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"code":"$code"}"""
                }.andReturn()
                .response
                .contentAsByteArray
        return accountId to
            mapper
                .readTree(body)
                .path("result")
                .path("accessToken")
                .asString()
    }

    companion object {
        private const val APP_TRACE_ID = "0af7651916cd43dd8448eb211c80319c"
    }
}
