package com.depromeet.team2

import com.depromeet.team2.member.service.MemberAvatarService
import com.depromeet.team2.member.storage.AvatarStorage
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.HttpHeaders.AUTHORIZATION
import org.springframework.http.HttpHeaders.CACHE_CONTROL
import org.springframework.http.HttpMethod
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PATCH
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@SpringBootTest(properties = ["APP_DEPLOYMENT_ENV=test"])
@AutoConfigureMockMvc
@Import(TestAuthConfiguration::class, TestcontainersConfiguration::class, RemainingApiFlowTest.Fixtures::class)
class RemainingApiFlowTest {
    @Autowired private lateinit var mvc: MockMvc

    @Autowired private lateinit var jdbc: JdbcClient

    @Autowired private lateinit var mapper: ObjectMapper

    @Autowired private lateinit var storage: TestAvatarStorage

    @Autowired private lateinit var avatars: MemberAvatarService

    @Test
    fun `제한 설정은 계정별로 공유하고 등록 재전송에는 현재 값을 반환한다`() {
        val token = login()
        val other = login()
        assertEquals(0, call(GET, RESTRICTIONS, token, expected = 200).size())

        val requestId = UUID.randomUUID()
        val original = restrictionRequest(requestId)
        val created = call(POST, RESTRICTIONS, token, original, 201)
        val id = created.path("id").asLong()
        val path = "$RESTRICTIONS/$id"
        assertEquals("22:00", created.path("freeUsageWindow").path("start").asString())
        assertEquals("08:00", created.path("freeUsageWindow").path("end").asString())
        val dayMask =
            jdbc
                .sql("SELECT restricted_days FROM app_restrictions WHERE id = :id")
                .param("id", id)
                .query { row, _ -> row.getInt(1) }
                .single()
        assertEquals(21, dayMask)

        val updated = call(PATCH, path, token, """{"intervalMinutes":30,"enabled":false}""", 200)
        assertEquals(id, updated.path("id").asLong())
        assertFalse(updated.path("enabled").asBoolean())
        assertEquals(30, updated.path("intervalMinutes").asInt())
        assertEquals(created.path("freeUsageWindow"), updated.path("freeUsageWindow"))
        assertEquals(updated, call(POST, RESTRICTIONS, token, original, 200))
        assertEquals(0, call(GET, RESTRICTIONS, other, expected = 200).size())
        assertEquals(
            "RESTRICTION_NOT_FOUND",
            call(PATCH, path, other, """{"enabled":true}""", 404).path("code").asString(),
        )
        call(DELETE, path, other, expected = 404)

        val cleared = call(PATCH, path, token, """{"freeUsageWindow":null,"enabled":true}""", 200)
        assertTrue(cleared.path("freeUsageWindow").isNull)
        assertTrue(cleared.path("enabled").asBoolean())
        assertEquals(updated.path("restrictedDays"), cleared.path("restrictedDays"))
        assertEquals(cleared, call(GET, RESTRICTIONS, token, expected = 200).path(0))
        call(DELETE, path, token, expected = 200)
        assertEquals(0, call(GET, RESTRICTIONS, token, expected = 200).size())
        val recreated = call(POST, RESTRICTIONS, token, original, 201)
        assertTrue(recreated.path("id").asLong() != id)
    }

    @Test
    fun `빈 요일과 잘못된 자유 시간 또는 일부만 유효한 수정은 저장하지 않는다`() {
        val token = login()
        val body = restrictionRequest()
        val created = call(POST, RESTRICTIONS, token, body, 201)
        val path = "$RESTRICTIONS/${created.path("id").asLong()}"
        val invalidPatches =
            listOf(
                "{}",
                """{"restrictedDays":[],"enabled":false}""",
                """{"restrictedDays":["MONDAY","MONDAY"]}""",
                """{"restrictedDays":[null]}""",
                """{"restrictedDays":[0]}""",
                """{"enabled":null,"intervalMinutes":30}""",
                """{"intervalMinutes":1441}""",
                """{"intervalMinutes":"30"}""",
                """{"freeUsageWindow":{"start":"22:00"}}""",
                """{"freeUsageWindow":{"start":"22:00","end":"22:00"}}""",
                """{"freeUsageWindow":{"start":"24:00","end":"08:00"}}""",
                """{"freeUsageWindow":{"start":"02:00:00","end":"08:00"}}""",
            )
        invalidPatches.forEach { call(PATCH, path, token, it, 400) }
        call(POST, RESTRICTIONS, token, body.replace(", \"enabled\":true", ""), 400)
        assertEquals(created, call(GET, RESTRICTIONS, token, expected = 200).path(0))
    }

    @Test
    fun `전체 미션은 서버에서 조회하고 계정별로 전부 OFF 설정할 수 있다`() {
        call(GET, MISSION_CATALOG, null, expected = 401)
        val token = login(createProfile = false)
        val catalog = call(GET, MISSION_CATALOG, token, expected = 200)
        val entries = catalog.values()
        assertEquals(listOf("example_focus", "example_breathe"), entries.map { it.path("missionId").asString() })
        for (entry in entries) {
            assertTrue(entry.path("title").asString().isNotBlank())
            assertTrue(entry.path("description").asString().isNotBlank())
        }

        call(POST, PROFILE, token, PROFILE_REQUEST, 201)
        assertEquals(0, call(GET, MISSIONS, token, expected = 200).path("disabledMissionIds").size())
        val focus = "$MISSIONS/example_focus"
        val breathe = "$MISSIONS/example_breathe"
        repeat(2) {
            val updated = call(PUT, focus, token, """{"enabled":false}""", 200)
            assertFalse(updated.path("enabled").asBoolean())
        }
        call(PUT, breathe, token, """{"enabled":false}""", 200)
        val disabled = call(GET, MISSIONS, token, expected = 200).path("disabledMissionIds")
        assertEquals(listOf("example_breathe", "example_focus"), disabled.values().map { it.asString() })
        assertEquals(catalog, call(GET, MISSION_CATALOG, token, expected = 200))
        assertEquals(
            "MISSION_UNKNOWN_ID",
            call(PUT, "$MISSIONS/unknown", token, """{"enabled":false}""", 400)
                .path("code")
                .asString(),
        )
        call(PUT, focus, token, """{"enabled":"true"}""", 400)
        call(PUT, focus, token, "{}", 400)
        call(PUT, focus, token, """{"enabled":true}""", 200)
        assertEquals(
            listOf("example_breathe"),
            call(GET, MISSIONS, token, expected = 200)
                .path("disabledMissionIds")
                .values()
                .map { it.asString() },
        )
    }

    @Test
    fun `성공과 오류 응답의 공통 시각을 밀리초 단위 UTC로 반환한다`() {
        val token = login(createProfile = false)
        val before = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        val success = send(GET, MISSION_CATALOG, token, null)
        val unauthorized = send(GET, MISSION_CATALOG, null, null)
        val after = Instant.now()
        assertEquals(200, success.status)
        assertEquals(401, unauthorized.status)

        val format = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z""")
        for (response in listOf(success, unauthorized)) {
            val timestamp = mapper.readTree(response.contentAsByteArray).path("timestamp").asString()
            assertTrue(format.matches(timestamp))
            assertTrue(Instant.parse(timestamp) in before..after)
        }
    }

    @Test
    fun `제한과 미션 설정과 수행 기록 및 집계에는 프로필이 필요하다`() {
        val token = login(createProfile = false)
        val attemptId = UUID.randomUUID()
        listOf(
            Triple(GET, RESTRICTIONS, null),
            Triple(POST, RESTRICTIONS, restrictionRequest()),
            Triple(PATCH, "$RESTRICTIONS/1", """{"enabled":false}"""),
            Triple(DELETE, "$RESTRICTIONS/1", null),
            Triple(GET, MISSIONS, null),
            Triple(PUT, "$MISSIONS/example_focus", """{"enabled":false}"""),
            Triple(POST, MISSION_ATTEMPTS, missionAttempt(attemptId)),
            Triple(POST, STOP_ATTEMPTS, stopAttempt(attemptId)),
            Triple(GET, "$COUNTS?timeZone=Asia%2FSeoul", null),
        ).forEach { (method, path, body) ->
            assertEquals("MEMBER_PROFILE_REQUIRED", call(method, path, token, body, 409).path("code").asString())
        }
    }

    @Test
    fun `동시 등록과 수행 기록 재전송이 데이터나 오늘 횟수를 중복시키지 않는다`() {
        val token = login()
        duplicatePosts(RESTRICTIONS, token, restrictionRequest())
        assertEquals(1, call(GET, RESTRICTIONS, token, expected = 200).size())
        val attemptId = UUID.randomUUID()
        val firstMission = duplicatePosts(MISSION_ATTEMPTS, token, missionAttempt(attemptId))
        val firstStop = duplicatePosts(STOP_ATTEMPTS, token, stopAttempt(attemptId))
        assertEquals(
            firstMission,
            call(POST, MISSION_ATTEMPTS, token, missionAttempt(attemptId, "2026-01-01T00:00:00Z", false), 200),
        )
        assertEquals(
            firstStop,
            call(POST, STOP_ATTEMPTS, token, stopAttempt(attemptId, "2026-01-01T00:00:00Z", false), 200),
        )
        val counts = call(GET, "$COUNTS?timeZone=Asia%2FSeoul", token, expected = 200)
        assertEquals(1, counts.path("missionCompletedCount").asInt())
        assertEquals(1, counts.path("appStopSuccessCount").asInt())

        val other = login()
        assertEquals(
            0,
            call(GET, "$COUNTS?timeZone=Asia%2FSeoul", other, expected = 200)
                .path("appStopSuccessCount")
                .asInt(),
        )
        call(POST, STOP_ATTEMPTS, other, stopAttempt(attemptId), 201)
    }

    @Test
    fun `오늘 집계는 요청 시간대의 자정 또는 성공 여부에 따라 달라진다`() {
        val token = login()
        val beforeMidnight = "2026-12-15T14:59:59.999999999Z"
        val atMidnight = "2026-12-15T15:00:00Z"
        call(POST, MISSION_ATTEMPTS, token, missionAttempt(UUID.randomUUID(), beforeMidnight), 201)
        call(POST, MISSION_ATTEMPTS, token, missionAttempt(UUID.randomUUID(), atMidnight), 201)
        call(POST, MISSION_ATTEMPTS, token, missionAttempt(UUID.randomUUID(), atMidnight, false), 201)
        call(POST, STOP_ATTEMPTS, token, stopAttempt(UUID.randomUUID(), atMidnight, false), 201)
        call(POST, STOP_ATTEMPTS, token, stopAttempt(UUID.randomUUID(), atMidnight), 201)
        val seoul = call(GET, COUNTS, token, expected = 200)
        assertEquals("Asia/Seoul", seoul.path("timeZone").asString())
        assertEquals(seoul, call(GET, "$COUNTS?timeZone=Asia%2FSeoul", token, expected = 200))
        assertEquals("2026-12-16", seoul.path("date").asString())
        assertEquals(1, seoul.path("missionCompletedCount").asInt())
        assertEquals(1, seoul.path("appStopSuccessCount").asInt())
        val utc = call(GET, "$COUNTS?timeZone=UTC", token, expected = 200)
        assertEquals("2026-12-15", utc.path("date").asString())
        assertEquals(2, utc.path("missionCompletedCount").asInt())
        assertEquals(1, utc.path("appStopSuccessCount").asInt())

        for (path in listOf("$COUNTS?timeZone=", "$COUNTS?timeZone=Not%2FAZone")) {
            val invalid = call(GET, path, token, expected = 400)
            assertEquals(
                "timeZone",
                invalid
                    .path("fieldErrors")
                    .path(0)
                    .path("field")
                    .asString(),
            )
        }
        for (time in listOf("2026-12-14T15:01:59Z", "2026-12-15T15:07:01Z", "2026-12-16T00:00:00+09:00")) {
            val invalid = call(POST, STOP_ATTEMPTS, token, stopAttempt(UUID.randomUUID(), time), 400)
            assertEquals(
                "occurredAt",
                invalid
                    .path("fieldErrors")
                    .path(0)
                    .path("field")
                    .asString(),
            )
        }
        call(POST, STOP_ATTEMPTS, token, stopAttempt(UUID.randomUUID(), "2026-12-14T15:02:00Z"), 201)
        call(POST, STOP_ATTEMPTS, token, stopAttempt(UUID.randomUUID(), "2026-12-15T15:07:00Z"), 201)
        val unknownMission = missionAttempt(UUID.randomUUID()).replace("example_focus", "unknown")
        assertEquals(
            "MISSION_UNKNOWN_ID",
            call(POST, MISSION_ATTEMPTS, token, unknownMission, 400).path("code").asString(),
        )
    }

    @Test
    fun `사진을 검증하고 교체가 확정된 뒤 기존 사진을 정리한다`() {
        val token = login(createProfile = false)
        val defaults = call(GET, DEFAULT_AVATARS, token, expected = 200)
        assertEquals("example_avatar", defaults.path(0).path("avatarId").asString())
        assertEquals("MEMBER_PROFILE_NOT_FOUND", upload(token, jpeg(), 404).path("code").asString())
        call(POST, PROFILE, token, PROFILE_REQUEST, 201)

        val png = imageBytes(width = 1, format = "png")
        assertEquals("MEMBER_UNSUPPORTED_AVATAR_FORMAT", upload(token, png, 415).path("code").asString())
        assertEquals(
            "COMMON_PAYLOAD_TOO_LARGE",
            upload(token, ByteArray(5 * 1024 * 1024 + 1), 413).path("code").asString(),
        )
        call(POST, AVATAR, token, "{}", 415)
        upload(token, jpeg(1025), 400)

        val metadata = "avatar-original-metadata".toByteArray()
        val raw = jpeg(1024)
        val rawWithMetadata =
            raw.copyOfRange(0, 2) +
                byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, (metadata.size + 2).toByte()) +
                metadata + raw.copyOfRange(2, raw.size)
        val first = upload(token, rawWithMetadata, 200)
        val firstId = UUID.fromString(first.path("avatarId").asString().removePrefix("upload_"))
        assertEquals(NOW.plusSeconds(900).toString(), first.path("avatarUrlExpiresAt").asString())
        val stored = storage.files.getValue(firstId)
        assertFalse(String(stored, Charsets.ISO_8859_1).contains(String(metadata)))
        assertEquals(1024, ImageIO.read(stored.inputStream()).width)

        val beforeFailure = storage.files.keys.toSet()
        storage.failNextSignature.set(true)
        upload(token, jpeg(), 500)
        assertEquals(beforeFailure, storage.files.keys.toSet())
        assertEquals(first, call(GET, PROFILE, token, expected = 200))

        val next = upload(token, jpeg(), 200)
        val nextId = UUID.fromString(next.path("avatarId").asString().removePrefix("upload_"))
        assertFalse(firstId in storage.files.keys)
        assertTrue(nextId in storage.files.keys)
        val orphan = UUID.randomUUID()
        storage.files[orphan] = jpeg()
        storage.createdAt[orphan] = NOW.minusSeconds(86_400)
        storage.createdAt[nextId] = NOW.minusSeconds(86_400)
        avatars.deleteUnreferencedUploads()
        assertFalse(orphan in storage.files.keys)
        assertTrue(nextId in storage.files.keys)
        val default = call(PATCH, PROFILE, token, """{"avatarId":"example_avatar"}""", 200)
        assertTrue(default.path("avatarUrlExpiresAt").isNull)
        assertFalse(nextId in storage.files.keys)
    }

    private fun duplicatePosts(
        path: String,
        token: String,
        json: String,
    ): JsonNode {
        val ready = CountDownLatch(2)
        val begin = CountDownLatch(1)
        val responses =
            Executors.newFixedThreadPool(2).use { executor ->
                val jobs =
                    (1..2).map {
                        executor.submit<MockHttpServletResponse> {
                            ready.countDown()
                            check(begin.await(5, TimeUnit.SECONDS))
                            send(POST, path, token, json)
                        }
                    }
                check(ready.await(5, TimeUnit.SECONDS))
                begin.countDown()
                jobs.map { it.get(10, TimeUnit.SECONDS) }
            }
        assertEquals(listOf(200, 201), responses.map { it.status }.sorted())
        val results = responses.map { mapper.readTree(it.contentAsByteArray).path("result") }
        assertEquals(results.first(), results.last())
        return results.first()
    }

    private fun upload(
        token: String,
        data: ByteArray,
        expected: Int,
    ): JsonNode {
        val image = MockMultipartFile("image", "photo.jpg", "image/jpeg", data)
        val response =
            mvc
                .perform(multipart(AVATAR).file(image).header(AUTHORIZATION, "Bearer $token"))
                .andReturn()
                .response
        if (expected == 200) assertEquals("no-store", response.getHeader(CACHE_CONTROL))
        return result(response, expected)
    }

    private fun login(createProfile: Boolean = true): String {
        val code = UUID.randomUUID().toString()
        val hash = MessageDigest.getInstance("SHA-256").digest(code.toByteArray()).toHexString()
        jdbc
            .sql(
                """
                INSERT INTO member_accounts (login_issuer, login_subject, temporary_code_hash, created_at, updated_at)
                VALUES ('temporary', :alias, :hash, LOCALTIMESTAMP, LOCALTIMESTAMP)
                """,
            ).param("alias", UUID.randomUUID().toString())
            .param("hash", hash)
            .update()
        val token =
            call(POST, "/api/v1/auth/temporary-login", null, """{"code":"$code"}""", 200)
                .path("accessToken")
                .asString()
        if (createProfile) call(POST, PROFILE, token, PROFILE_REQUEST, 201)
        return token
    }

    private fun call(
        method: HttpMethod,
        path: String,
        token: String?,
        json: String? = null,
        expected: Int,
    ): JsonNode = result(send(method, path, token, json), expected)

    private fun send(
        method: HttpMethod,
        path: String,
        token: String?,
        json: String?,
    ): MockHttpServletResponse {
        val request = request(method, java.net.URI.create(path))
        if (token != null) request.header(AUTHORIZATION, "Bearer $token")
        if (json != null) request.contentType(MediaType.APPLICATION_JSON).content(json)
        return mvc.perform(request).andReturn().response
    }

    private fun result(
        response: MockHttpServletResponse,
        expected: Int,
    ): JsonNode {
        assertEquals(expected, response.status, response.contentAsString)
        val body = mapper.readTree(response.contentAsByteArray)
        return if (expected < 400) body.path("result") else body
    }

    private fun restrictionRequest(id: UUID = UUID.randomUUID()) =
        """{"clientRequestId":"$id","intervalMinutes":60,"restrictedDays":["MONDAY","WEDNESDAY","FRIDAY"],
            "freeUsageWindow":{"start":"22:00","end":"08:00"}, "enabled":true}"""

    private fun missionAttempt(
        id: UUID,
        time: String = NOW.toString(),
        completed: Boolean = true,
    ) = """{"attemptId":"$id","missionId":"example_focus","completed":$completed,"occurredAt":"$time"}"""

    private fun stopAttempt(
        id: UUID,
        time: String = NOW.toString(),
        selected: Boolean = true,
    ) = """{"attemptId":"$id","stopSelected":$selected,"occurredAt":"$time"}"""

    private fun jpeg(width: Int = 1): ByteArray = imageBytes(width, "jpeg")

    private fun imageBytes(
        width: Int,
        format: String,
    ): ByteArray =
        ByteArrayOutputStream().use {
            check(ImageIO.write(BufferedImage(width, 1, BufferedImage.TYPE_INT_RGB), format, it))
            it.toByteArray()
        }

    @TestConfiguration(proxyBeanMethods = false)
    class Fixtures {
        @Bean
        @Primary
        fun activityClock(): Clock = Clock.fixed(NOW, ZoneOffset.UTC)

        @Bean
        fun avatarStorage() = TestAvatarStorage()
    }

    class TestAvatarStorage : AvatarStorage {
        val files = ConcurrentHashMap<UUID, ByteArray>()
        val createdAt = ConcurrentHashMap<UUID, Instant>()
        val failNextSignature = AtomicBoolean()

        override fun put(
            id: UUID,
            jpeg: ByteArray,
        ) {
            files[id] = jpeg
            createdAt[id] = NOW
        }

        override fun signedUrl(
            id: UUID,
            expiresAt: Instant,
        ): String {
            check(!failNextSignature.getAndSet(false))
            return "https://images.example.invalid/avatars/uploads/$id?Expires=${expiresAt.epochSecond}"
        }

        override fun delete(id: UUID) {
            files.remove(id)
            createdAt.remove(id)
        }

        override fun uploadsBefore(cutoff: Instant): Sequence<UUID> =
            createdAt.asSequence().filter { !it.value.isAfter(cutoff) }.map { it.key }
    }

    companion object {
        private val NOW = Instant.parse("2026-12-15T15:02:00Z")
        private const val PROFILE = "/api/v1/me/profile"
        private const val PROFILE_REQUEST = """{"hourlyRateKrw":12000}"""
        private const val DEFAULT_AVATARS = "/api/v1/profile-avatars"
        private const val AVATAR = "$PROFILE/avatar"
        private const val RESTRICTIONS = "/api/v1/me/app-restrictions"
        private const val MISSION_CATALOG = "/api/v1/missions"
        private const val MISSIONS = "/api/v1/me/mission-settings"
        private const val MISSION_ATTEMPTS = "/api/v1/me/mission-attempts"
        private const val STOP_ATTEMPTS = "/api/v1/me/app-stop-attempts"
        private const val COUNTS = "/api/v1/me/activity-counts"
    }
}
