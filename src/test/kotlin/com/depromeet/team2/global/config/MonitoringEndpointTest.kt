package com.depromeet.team2.global.config

import com.depromeet.team2.TestAuthConfiguration
import com.depromeet.team2.TestcontainersConfiguration
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import tools.jackson.databind.ObjectMapper
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@SpringBootTest(properties = ["APP_DEPLOYMENT_ENV=prod"])
@AutoConfigureMockMvc
@AutoConfigureMetrics
@Import(TestAuthConfiguration::class, TestcontainersConfiguration::class)
class MonitoringEndpointTest {
    @Autowired
    private lateinit var mvc: MockMvc

    @Autowired
    private lateinit var mapper: ObjectMapper

    @Test
    fun `readyz 와 livez 는 메인 포트에서 응답한다`() {
        val readiness = mvc.get("/readyz").andReturn().response
        assertEquals(200, readiness.status)
        assertEquals("UP", mapper.readTree(readiness.contentAsByteArray).path("status").asString())
        assertEquals(
            200,
            mvc
                .get("/livez")
                .andReturn()
                .response.status,
        )
    }

    @Test
    fun `요청 지표는 공통 태그와 고정 구간으로 노출하고, 수집 · health 요청은 빼고 센다`() {
        // 보안 필터를 통과해 MVC 핸들러까지 가는 공개 API 로 요청 지표를 만든다.
        val login =
            mvc
                .post("/api/v1/auth/temporary-login") {
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"code":"not-registered"}"""
                }.andReturn()
                .response
        assertEquals(401, login.status, login.contentAsString)
        assertTrue(login.contentAsString.contains("AUTH_INVALID_TEMP_CODE"), login.contentAsString)
        mvc.get("/readyz")

        val metrics =
            mvc
                .get("/actuator/prometheus")
                .andReturn()
                .response.contentAsString
                .lines()
        val requests = metrics.filter { it.startsWith("http_server_requests_seconds_bucket{") }

        assertTrue(requests.any { "uri=\"/api/v1/auth/temporary-login\"" in it }, requests.joinToString("\n"))
        assertTrue(requests.all { "application=\"team2-server\"" in it && "env=\"prod\"" in it })
        assertFalse(requests.any { "uri=\"/actuator" in it || "uri=\"/readyz\"" in it || "uri=\"/livez\"" in it })
        val buckets = requests.mapNotNull { Regex("le=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }.toSet()
        assertEquals(setOf("0.05", "0.1", "0.2", "0.5", "1.0", "2.0", "5.0", "+Inf"), buckets)
    }
}
