package com.depromeet.team2

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import java.time.ZoneId
import kotlin.test.assertEquals

@Import(TestAuthConfiguration::class, TestcontainersConfiguration::class)
@SpringBootTest(properties = ["APP_DEPLOYMENT_ENV=test"])
@AutoConfigureMockMvc
class Team2ServerApplicationTests {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun contextLoads() {
    }

    @Test
    fun `기본 타임존은 Asia_Seoul 이다`() {
        assertEquals(ZoneId.of("Asia/Seoul"), ZoneId.systemDefault())
    }

    @Test
    fun `테스트 환경에서도 등록되지 않은 임시 코드는 거절한다`() {
        mockMvc
            .post("/api/v1/auth/temporary-login") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"code":"any"}"""
            }.andExpect {
                status { isUnauthorized() }
                jsonPath("$.code") { value("AUTH_INVALID_TEMP_CODE") }
            }
    }
}
