package com.depromeet.team2

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.depromeet.team2.global.exception.GlobalExceptionHandler
import com.depromeet.team2.member.dto.PresignedAvatarUpload
import com.depromeet.team2.member.service.MemberAvatarService
import com.depromeet.team2.member.service.MemberProfileService
import com.depromeet.team2.member.storage.AvatarJpeg
import com.depromeet.team2.member.storage.AvatarStorage
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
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
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.transaction.support.TransactionSynchronizationManager
import software.amazon.awssdk.core.exception.SdkClientException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
        val missionIds = entries.map { it.path("missionId").asString() }
        assertEquals(listOf("singing", "cat", "pop", "tree"), missionIds)
        assertEquals(
            listOf("싱잉볼 두드리기", "고양이 쓰다듬기", "뽁뽁이 터트리기", "트리 꾸미기"),
            entries.map { it.path("title").asString() },
        )
        assertFalse(entries.any { it.has("description") })

        val profile = call(POST, PROFILE, token, PROFILE_REQUEST, 201)
        jdbc
            .sql("INSERT INTO disabled_missions (account_id, mission_id) VALUES (:accountId, 'example_focus')")
            .param("accountId", profile.path("accountId").asLong())
            .update()
        assertEquals(0, call(GET, MISSIONS, token, expected = 200).path("disabledMissionIds").size())
        val singing = "$MISSIONS/singing"
        for (id in missionIds) {
            val updated = call(PUT, "$MISSIONS/$id", token, """{"enabled":false}""", 200)
            assertFalse(updated.path("enabled").asBoolean())
        }
        call(PUT, singing, token, """{"enabled":false}""", 200)
        val disabled = call(GET, MISSIONS, token, expected = 200).path("disabledMissionIds")
        assertEquals(missionIds.sorted(), disabled.values().map { it.asString() })
        assertEquals(catalog, call(GET, MISSION_CATALOG, token, expected = 200))
        assertEquals(
            "MISSION_UNKNOWN_ID",
            call(PUT, "$MISSIONS/unknown", token, """{"enabled":false}""", 400)
                .path("code")
                .asString(),
        )
        call(PUT, singing, token, """{"enabled":"true"}""", 400)
        call(PUT, singing, token, "{}", 400)
        call(PUT, singing, token, """{"enabled":true}""", 200)
        assertEquals(
            listOf("cat", "pop", "tree"),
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
            Triple(PUT, "$MISSIONS/singing", """{"enabled":false}"""),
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
        val beforeUtcMidnight = "2026-12-14T23:59:59.999999999Z"
        val utcMidnight = "2026-12-15T00:00:00Z"
        val beforeSeoulMidnight = "2026-12-15T14:59:59.999999999Z"
        val seoulMidnight = "2026-12-15T15:00:00Z"
        call(POST, MISSION_ATTEMPTS, token, missionAttempt(UUID.randomUUID(), beforeUtcMidnight), 201)
        call(POST, MISSION_ATTEMPTS, token, missionAttempt(UUID.randomUUID(), utcMidnight), 201)
        call(POST, MISSION_ATTEMPTS, token, missionAttempt(UUID.randomUUID(), beforeSeoulMidnight), 201)
        call(POST, MISSION_ATTEMPTS, token, missionAttempt(UUID.randomUUID(), seoulMidnight), 201)
        call(POST, MISSION_ATTEMPTS, token, missionAttempt(UUID.randomUUID(), seoulMidnight, false), 201)
        call(POST, STOP_ATTEMPTS, token, stopAttempt(UUID.randomUUID(), seoulMidnight, false), 201)
        call(POST, STOP_ATTEMPTS, token, stopAttempt(UUID.randomUUID(), seoulMidnight), 201)
        val utc = call(GET, "$COUNTS?timeZone=UTC", token, expected = 200)
        assertEquals("UTC", utc.path("timeZone").asString())
        assertEquals("2026-12-15", utc.path("date").asString())
        assertEquals(3, utc.path("missionCompletedCount").asInt())
        assertEquals(1, utc.path("appStopSuccessCount").asInt())
        val seoul = call(GET, COUNTS, token, expected = 200)
        assertEquals("Asia/Seoul", seoul.path("timeZone").asString())
        assertEquals(seoul, call(GET, "$COUNTS?timeZone=Asia%2FSeoul", token, expected = 200))
        assertEquals(seoul, call(GET, "$COUNTS?timeZone=", token, expected = 200))
        assertEquals("2026-12-16", seoul.path("date").asString())
        assertEquals(1, seoul.path("missionCompletedCount").asInt())
        assertEquals(1, seoul.path("appStopSuccessCount").asInt())

        for (path in listOf("$COUNTS?timeZone=%20", "$COUNTS?timeZone=Not%2FAZone")) {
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
        val unknownMission = missionAttempt(UUID.randomUUID(), missionId = "unknown")
        assertEquals(
            "MISSION_UNKNOWN_ID",
            call(POST, MISSION_ATTEMPTS, token, unknownMission, 400).path("code").asString(),
        )
    }

    @Test
    fun `단말이 S3로 직접 올린 사진을 검증하고 교체 확정 뒤 기존 사진을 정리한다`() {
        val token = login(createProfile = false)
        val defaults = call(GET, DEFAULT_AVATARS, token, expected = 200)
        assertEquals("default", defaults.path(0).path("avatarId").asString())
        assertEquals("MEMBER_PROFILE_NOT_FOUND", issueUpload(token, jpeg(), 404).path("code").asString())
        call(POST, PROFILE, token, PROFILE_REQUEST, 201)
        call(POST, AVATAR_UPLOADS, token, """{"contentLength":5242881,"checksumSha256":"${checksum(jpeg())}"}""", 400)
        call(POST, AVATAR_UPLOADS, token, """{"contentLength":1,"checksumSha256":"invalid"}""", 400)

        val raw = jpeg(1024)
        val issued = issueUpload(token, raw)
        val firstId = UUID.fromString(issued.path("uploadId").asString())
        assertEquals(NOW.plusSeconds(300).toString(), issued.path("uploadUrlExpiresAt").asString())
        assertEquals(NOW.plusSeconds(900).toString(), issued.path("completeBy").asString())
        assertEquals(raw.size.toString(), issued.path("headers").path("content-length").asString())
        assertEquals(checksum(raw), issued.path("headers").path("x-amz-checksum-sha256").asString())
        assertFalse(firstId in storage.files.keys)
        assertEquals("MEMBER_AVATAR_UPLOAD_NOT_READY", completeUpload(token, firstId, 409).path("code").asString())
        assertEquals("MEMBER_AVATAR_UPLOAD_NOT_FOUND", completeUpload(login(), firstId, 404).path("code").asString())

        storage.uploadFromDevice(firstId, raw)
        val first = completeUpload(token, firstId)
        assertEquals("upload_$firstId", first.path("avatarId").asString())
        assertEquals(NOW.plusSeconds(900).toString(), first.path("avatarUrlExpiresAt").asString())
        assertTrue(raw.contentEquals(storage.files.getValue(firstId)))
        assertEquals(first, completeUpload(token, firstId))

        val nextPhoto = jpeg()
        val nextId = UUID.fromString(issueUpload(token, nextPhoto).path("uploadId").asString())
        storage.uploadFromDevice(nextId, nextPhoto)
        storage.failNextVerification.set(true)
        assertEquals(
            "MEMBER_AVATAR_STORAGE_UNAVAILABLE",
            completeUpload(token, nextId, 503).path("code").asString(),
        )
        assertEquals(first, call(GET, PROFILE, token, expected = 200))

        storage.failNextSignature.set(true)
        completeUpload(token, nextId, 500)
        assertTrue(firstId in storage.files.keys)
        assertTrue(nextId in storage.files.keys)
        assertEquals(first, call(GET, PROFILE, token, expected = 200))

        val next = completeUpload(token, nextId)
        assertEquals("upload_$nextId", next.path("avatarId").asString())
        assertFalse(firstId in storage.files.keys)
        assertEquals(
            "MEMBER_AVATAR_UPLOAD_ALREADY_COMPLETED",
            completeUpload(token, firstId, 409).path("code").asString(),
        )
        val orphan = UUID.randomUUID()
        storage.files[orphan] = jpeg()
        storage.createdAt[orphan] = NOW.minusSeconds(86_400)
        storage.createdAt[nextId] = NOW.minusSeconds(86_400)
        avatars.deleteUnreferencedUploads()
        assertFalse(orphan in storage.files.keys)
        assertTrue(nextId in storage.files.keys)
        val default = call(PATCH, PROFILE, token, """{"avatarId":"default"}""", 200)
        assertEquals(defaults.path(0).path("avatarUrl").asString(), default.path("avatarUrl").asString())
        assertTrue(default.path("avatarUrlExpiresAt").isNull)
        assertFalse(nextId in storage.files.keys)
    }

    @Test
    fun `사진 확정은 저장소 오류와 최초 확정을 각각 한 번 기록한다`() {
        val token = login()
        val photo = jpeg()
        val uploadId = UUID.fromString(issueUpload(token, photo).path("uploadId").asString())
        storage.uploadFromDevice(uploadId, photo)

        val loggers =
            listOf(
                GlobalExceptionHandler::class.java,
                MemberAvatarService::class.java,
                MemberProfileService::class.java,
            ).map { LoggerFactory.getLogger(it) as Logger }
        val events = ListAppender<ILoggingEvent>()
        events.start()
        loggers.forEach { it.addAppender(events) }
        try {
            storage.failNextVerification.set(true)
            assertEquals(
                "MEMBER_AVATAR_STORAGE_UNAVAILABLE",
                completeUpload(token, uploadId, 503).path("code").asString(),
            )
            val failure = events.list.single()
            assertEquals(Level.ERROR, failure.level)
            assertTrue(failure.formattedMessage.contains("프로필 사진 업로드 확인 실패 type=SdkClientException"))
            assertNull(failure.throwableProxy.cause)

            events.list.clear()
            completeUpload(token, uploadId)
            completeUpload(token, uploadId)
            val success = events.list.single()
            assertEquals(Level.INFO, success.level)
            assertTrue(success.formattedMessage.startsWith("프로필 사진 업로드 확정 완료 "))
            assertTrue(success.formattedMessage.contains("uploadId=$uploadId"))
        } finally {
            loggers.forEach { it.detachAppender(events) }
            events.stop()
        }
    }

    @Test
    fun `만료되거나 일치하지 않는 업로드와 잘못된 JPEG를 프로필에 연결하지 않는다`() {
        val token = login()
        val original = call(GET, PROFILE, token, expected = 200)
        val png = imageBytes(width = 1, format = "png")
        val pngId = UUID.fromString(issueUpload(token, png).path("uploadId").asString())
        storage.uploadFromDevice(pngId, png)
        assertEquals("MEMBER_UNSUPPORTED_AVATAR_FORMAT", completeUpload(token, pngId, 415).path("code").asString())

        val oversized = jpeg(1025)
        val oversizedId = UUID.fromString(issueUpload(token, oversized).path("uploadId").asString())
        storage.uploadFromDevice(oversizedId, oversized)
        completeUpload(token, oversizedId, 400)

        val mismatched = UUID.fromString(issueUpload(token, jpeg()).path("uploadId").asString())
        storage.uploadFromDevice(mismatched, jpeg(2))
        assertEquals("MEMBER_AVATAR_UPLOAD_MISMATCH", completeUpload(token, mismatched, 400).path("code").asString())

        val expiredPhoto = jpeg()
        val expired = UUID.fromString(issueUpload(token, expiredPhoto).path("uploadId").asString())
        storage.uploadFromDevice(expired, expiredPhoto)
        jdbc
            .sql("UPDATE member_avatar_uploads SET expires_at = :expiresAt WHERE id = :id")
            .param("expiresAt", NOW.minusSeconds(86_401).atOffset(ZoneOffset.UTC))
            .param("id", expired)
            .update()
        assertEquals("MEMBER_AVATAR_UPLOAD_EXPIRED", completeUpload(token, expired, 409).path("code").asString())
        assertEquals(original, call(GET, PROFILE, token, expected = 200))
        storage.createdAt[expired] = NOW.minusSeconds(86_400)
        avatars.deleteUnreferencedUploads()
        assertFalse(expired in storage.files.keys)
        assertEquals("MEMBER_AVATAR_UPLOAD_NOT_FOUND", completeUpload(token, expired, 404).path("code").asString())
    }

    @Test
    fun `동시 사진 업로드 검증은 DB 락 없이 수행하고 마지막 프로필 사진만 남긴다`() {
        val token = login()
        val before = storage.files.keys.toSet()
        val data = jpeg()
        val ids = (1..2).map { UUID.fromString(issueUpload(token, data).path("uploadId").asString()) }
        ids.forEach { storage.uploadFromDevice(it, data) }
        val ready = CountDownLatch(2)
        storage.beforeVerification = {
            ready.countDown()
            check(ready.await(5, TimeUnit.SECONDS))
        }
        val results =
            try {
                Executors.newFixedThreadPool(2).use { executor ->
                    val uploads = ids.map { id -> executor.submit<JsonNode> { completeUpload(token, id) } }
                    uploads.map { it.get(10, TimeUnit.SECONDS) }
                }
            } finally {
                storage.beforeVerification = null
            }

        val current = call(GET, PROFILE, token, expected = 200)
        val currentId = UUID.fromString(current.path("avatarId").asString().removePrefix("upload_"))
        assertEquals(2, results.map { it.path("avatarId").asString() }.toSet().size)
        assertTrue(current in results)
        assertEquals(before + currentId, storage.files.keys.toSet())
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

    private fun issueUpload(
        token: String,
        data: ByteArray,
        expected: Int = 201,
    ): JsonNode {
        val response =
            send(
                POST,
                AVATAR_UPLOADS,
                token,
                """{"contentLength":${data.size},"checksumSha256":"${checksum(data)}"}""",
            )
        if (expected == 201) assertEquals("no-store", response.getHeader(CACHE_CONTROL))
        return result(response, expected)
    }

    private fun completeUpload(
        token: String,
        id: UUID,
        expected: Int = 200,
    ): JsonNode {
        val response = send(POST, "$AVATAR_UPLOADS/$id/complete", token, null)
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
                VALUES ('temporary', :alias, :hash, CURRENT_TIMESTAMP AT TIME ZONE 'UTC',
                        CURRENT_TIMESTAMP AT TIME ZONE 'UTC')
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
        missionId: String = "singing",
    ) = """{"attemptId":"$id","missionId":"$missionId","completed":$completed,"occurredAt":"$time"}"""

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
        val failNextVerification = AtomicBoolean()
        val failNextSignature = AtomicBoolean()

        @Volatile var beforeVerification: (() -> Unit)? = null

        override fun presignUpload(
            id: UUID,
            contentLength: Long,
            checksumSha256: String,
            validity: Duration,
        ): PresignedAvatarUpload {
            check(!TransactionSynchronizationManager.isActualTransactionActive())
            return PresignedAvatarUpload(
                "https://uploads.example.invalid/avatars/uploads/$id",
                mapOf("content-length" to contentLength.toString(), "x-amz-checksum-sha256" to checksumSha256),
                NOW.plus(validity),
            )
        }

        fun uploadFromDevice(
            id: UUID,
            data: ByteArray,
        ) {
            check(files.putIfAbsent(id, data) == null)
            createdAt[id] = NOW
        }

        override fun matchesUpload(
            id: UUID,
            contentLength: Long,
            checksumSha256: String,
        ): Boolean? {
            check(!TransactionSynchronizationManager.isActualTransactionActive())
            beforeVerification?.invoke()
            if (failNextVerification.getAndSet(false)) throw SdkClientException.create("Storage unavailable")
            return files[id]?.let { it.size.toLong() == contentLength && checksum(it) == checksumSha256 }
        }

        override fun readJpegHeader(id: UUID): ByteArray? {
            check(!TransactionSynchronizationManager.isActualTransactionActive())
            return files[id]?.let { it.copyOf(minOf(it.size, AvatarJpeg.MAX_HEADER_BYTES)) }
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
        private fun checksum(data: ByteArray): String =
            Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(data))

        private val NOW = Instant.parse("2026-12-15T15:02:00Z")
        private const val PROFILE = "/api/v1/me/profile"
        private const val PROFILE_REQUEST = """{"hourlyRateKrw":12000}"""
        private const val DEFAULT_AVATARS = "/api/v1/profile-avatars"
        private const val AVATAR_UPLOADS = "$PROFILE/avatar/uploads"
        private const val RESTRICTIONS = "/api/v1/me/app-restrictions"
        private const val MISSION_CATALOG = "/api/v1/missions"
        private const val MISSIONS = "/api/v1/me/mission-settings"
        private const val MISSION_ATTEMPTS = "/api/v1/me/mission-attempts"
        private const val STOP_ATTEMPTS = "/api/v1/me/app-stop-attempts"
        private const val COUNTS = "/api/v1/me/activity-counts"
    }
}
