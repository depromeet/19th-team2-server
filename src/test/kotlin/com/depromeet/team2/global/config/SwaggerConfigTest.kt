package com.depromeet.team2.global.config

import com.depromeet.team2.TestAuthConfiguration
import com.depromeet.team2.TestcontainersConfiguration
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest(properties = ["APP_DEPLOYMENT_ENV=prod"])
@AutoConfigureMockMvc
@Import(SwaggerConfigTest.TestApi::class, TestAuthConfiguration::class, TestcontainersConfiguration::class)
class SwaggerConfigTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `API 문서 JSON 을 내려준다`() {
        val profile = "$.components.schemas.ApiResponseMemberProfileResponse.properties"
        val error = "$.components.schemas.ErrorResponse.properties"
        mockMvc.get("/v3/api-docs").andExpect {
            status { isOk() }
            jsonPath("$.info.title") { value("Team2 API") }
            jsonPath("$.components.securitySchemes.bearerAuth.scheme") { value("bearer") }
            jsonPath("$profile.success.type") { value("boolean") }
            jsonPath("$profile.isSuccess") { doesNotExist() }
            jsonPath("$error.success.type") { value("boolean") }
            jsonPath("$error.isSuccess") { doesNotExist() }
            jsonPath("$profile.timestamp.example") { value("2026-12-16T13:00:46.520Z") }
            jsonPath("$error.timestamp.example") { value("2026-12-16T13:00:46.520Z") }
            jsonPath("$.components.schemas.MemberProfileResponse.properties.createdAt.format") { value("date-time") }
        }
    }

    @Test
    fun `인증과 프로필 API 문서에 태그와 요약 및 생성 응답을 제공한다`() {
        val login = "$.paths['/api/v1/auth/temporary-login'].post"
        val profile = "$.paths['/api/v1/me/profile']"
        mockMvc.get("/v3/api-docs").andExpect {
            status { isOk() }
            jsonPath("$login.tags[0]") { value("인증") }
            jsonPath("$login.summary") { value("임시 코드로 로그인") }
            jsonPath("$profile.get.tags[0]") { value("회원 프로필") }
            jsonPath("$profile.get.summary") { value("내 프로필 조회") }
            jsonPath("$profile.post.summary") { value("내 프로필 생성") }
            jsonPath("$profile.patch.summary") { value("내 프로필 수정") }
            jsonPath("$profile.post.responses['200'].content") { exists() }
            jsonPath("$profile.post.responses['201'].content") { exists() }
            jsonPath("$profile.post.responses['201'].headers.Location") { exists() }
            jsonPath("$profile.post.responses['409'].content['application/json'].schema['\$ref']") {
                value("#/components/schemas/ErrorResponse")
            }
        }
    }

    @Test
    fun `API 문서 JSON 의 경로는 이름순이다`() {
        val body =
            mockMvc
                .get("/v3/api-docs")
                .andReturn()
                .response.contentAsString
        val paths = listOf("/test/swagger/a", "/test/swagger/b")
        paths.forEach { assertTrue(body.contains("\"$it\":"), "$it 가 API 문서에 없습니다") }
        assertEquals(paths, paths.sortedBy { body.indexOf("\"$it\":") })
    }

    @Test
    fun `신규 API 문서에 직접 업로드와 재요청 응답을 제공한다`() {
        val upload = "$.paths['/api/v1/me/profile/avatar/uploads'].post"
        val complete = "$.paths['/api/v1/me/profile/avatar/uploads/{uploadId}/complete'].post"
        val restrictions = "$.paths['/api/v1/me/app-restrictions'].post"
        val attempts = "$.paths['/api/v1/me/mission-attempts'].post"
        mockMvc.get("/v3/api-docs").andExpect {
            status { isOk() }
            jsonPath("$upload.requestBody.content['application/json'].schema") { exists() }
            jsonPath("$upload.responses['201'].content") { exists() }
            jsonPath("$complete.parameters[0].name") { value("uploadId") }
            jsonPath("$complete.responses['200'].content") { exists() }
            jsonPath("$restrictions.responses['200'].content") { exists() }
            jsonPath("$restrictions.responses['201'].content") { exists() }
            jsonPath("$attempts.responses['200'].content") { exists() }
            jsonPath("$attempts.responses['201'].content") { exists() }
        }
    }

    @Test
    fun `전체 미션 경로와 선택적 집계 시간대 기본값을 문서화한다`() {
        val parameter = "$.paths['/api/v1/me/activity-counts'].get.parameters[0]"
        mockMvc.get("/v3/api-docs").andExpect {
            status { isOk() }
            jsonPath("$.paths['/api/v1/missions'].get.summary") { value("전체 미션 목록 조회") }
            jsonPath("$parameter.name") { value("timeZone") }
            jsonPath("$parameter.required") { value(false) }
            jsonPath("$parameter.schema.default") { value("Asia/Seoul") }
        }
    }

    @Test
    fun `서버 주소는 상대 경로라 프록시 뒤에서도 연 주소를 따라간다`() {
        mockMvc.get("/v3/api-docs").andExpect {
            jsonPath("$.servers.length()") { value(1) }
            jsonPath("$.servers[0].url") { value("/") }
        }
    }

    @Test
    fun `Swagger UI 는 태그와 API 를 이름순으로 정렬한다`() {
        mockMvc.get("/v3/api-docs/swagger-config").andExpect {
            jsonPath("$.tagsSorter") { value("alpha") }
            jsonPath("$.operationsSorter") { value("alpha") }
        }
    }

    @Test
    fun `Swagger UI 화면을 내려준다`() {
        mockMvc.get("/swagger-ui/index.html").andExpect {
            status { isOk() }
        }
    }

    @TestConfiguration
    @RestController
    class TestApi {
        @GetMapping("/test/swagger/b")
        fun b() = Unit

        @GetMapping("/test/swagger/a")
        fun a() = Unit
    }
}
