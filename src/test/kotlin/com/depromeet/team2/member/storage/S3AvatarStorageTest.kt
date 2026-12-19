package com.depromeet.team2.member.storage

import org.junit.jupiter.api.Test
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.ResponseBytes
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.ChecksumMode
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.GetObjectResponse
import software.amazon.awssdk.services.s3.model.HeadObjectRequest
import software.amazon.awssdk.services.s3.model.HeadObjectResponse
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response
import software.amazon.awssdk.services.s3.model.S3Exception
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import java.net.URI
import java.net.URLDecoder
import java.security.KeyPairGenerator
import java.security.Signature
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class S3AvatarStorageTest {
    @Test
    fun `PUT 서명은 사진의 크기와 체크섬 및 덮어쓰기 방지 헤더를 포함한다`() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val id = UUID.randomUUID()
        val checksum = Base64.getEncoder().encodeToString(ByteArray(32))
        val upload =
            presigner().use { presigner ->
                s3Client().use { s3 ->
                    S3AvatarStorage(
                        s3,
                        presigner,
                        "test-bucket",
                        "https://images.example.invalid",
                        "test-key",
                        keys.private,
                    ).presignUpload(id, 1234, checksum, Duration.ofMinutes(5))
                }
            }
        val uri = URI.create(upload.url)
        val query =
            uri.rawQuery.split("&").associate {
                it.substringBefore("=") to
                    URLDecoder.decode(it.substringAfter("="), Charsets.UTF_8)
            }
        assertEquals("/avatars/uploads/$id", uri.path)
        assertEquals("300", query["X-Amz-Expires"])
        assertEquals("1234", upload.headers["content-length"])
        assertEquals("image/jpeg", upload.headers["content-type"])
        assertEquals("max-age=0, s-maxage=900, must-revalidate", upload.headers["cache-control"])
        assertEquals("*", upload.headers["if-none-match"])
        assertEquals(checksum, upload.headers["x-amz-checksum-sha256"])
        assertEquals(upload.headers.keys + "host", query.getValue("X-Amz-SignedHeaders").split(";").toSet())
    }

    @Test
    fun `직접 업로드 확인 시 체크섬을 조회하고 JPEG 앞부분만 읽는다`() {
        val id = UUID.randomUUID()
        val key = "avatars/uploads/$id"
        val checksum = Base64.getEncoder().encodeToString(ByteArray(32))
        val header = byteArrayOf(1, 2, 3)
        var exists = false
        val s3 =
            object : S3Client {
                override fun headObject(request: HeadObjectRequest): HeadObjectResponse {
                    assertEquals(key, request.key())
                    assertEquals(ChecksumMode.ENABLED, request.checksumMode())
                    if (!exists) throw S3Exception.builder().statusCode(403).build()
                    return HeadObjectResponse
                        .builder()
                        .contentLength(1234)
                        .contentType("image/jpeg")
                        .checksumSHA256(checksum)
                        .cacheControl("max-age=0, s-maxage=900, must-revalidate")
                        .build()
                }

                override fun listObjectsV2(request: ListObjectsV2Request): ListObjectsV2Response {
                    assertEquals(key, request.prefix())
                    return ListObjectsV2Response.builder().contents(emptyList()).build()
                }

                override fun getObjectAsBytes(request: GetObjectRequest): ResponseBytes<GetObjectResponse> {
                    assertEquals(key, request.key())
                    assertEquals("bytes=0-65535", request.range())
                    return ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), header)
                }

                override fun serviceName() = "s3"

                override fun close() = Unit
            }
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        presigner().use { presigner ->
            val storage =
                S3AvatarStorage(
                    s3,
                    presigner,
                    "test-bucket",
                    "https://images.example.invalid",
                    "test-key",
                    keys.private,
                )
            assertNull(storage.matchesUpload(id, 1234, checksum))
            exists = true
            assertEquals(true, storage.matchesUpload(id, 1234, checksum))
            assertEquals(false, storage.matchesUpload(id, 4321, checksum))
            assertTrue(header.contentEquals(storage.readJpegHeader(id)))
        }
    }

    @Test
    fun `업로드 경로와 만료 시각을 CloudFront 공개 키로 검증할 수 있게 서명한다`() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val id = UUID.randomUUID()
        val expiresAt = Instant.parse("2026-12-15T15:15:00Z")
        val origin = "https://images.example.invalid"
        val resource = "$origin/avatars/uploads/$id"
        val url =
            presigner().use { presigner ->
                s3Client().use {
                    S3AvatarStorage(
                        it,
                        presigner,
                        "unused-test-bucket",
                        origin,
                        "test-public-key",
                        keys.private,
                    ).signedUrl(id, expiresAt)
                }
            }
        val query =
            URI
                .create(url)
                .rawQuery
                .split("&")
                .associate { it.substringBefore("=") to it.substringAfter("=") }
        assertEquals(resource, url.substringBefore("?"))
        assertEquals(expiresAt.epochSecond.toString(), query["Expires"])
        assertEquals("test-public-key", query["Key-Pair-Id"])
        assertEquals("SHA256", query["Hash-Algorithm"])

        val signature =
            query
                .getValue("Signature")
                .replace('-', '+')
                .replace('~', '/')
                .replace('_', '=')
        val policy =
            """
            {"Statement":[{"Resource":"$resource","Condition":{"DateLessThan":{"AWS:EpochTime":${expiresAt.epochSecond}}}}]}
            """.trim()
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(keys.public)
        verifier.update(policy.toByteArray())
        assertTrue(verifier.verify(Base64.getDecoder().decode(signature)))
    }

    private fun presigner() =
        S3Presigner
            .builder()
            .region(Region.AP_NORTHEAST_2)
            .credentialsProvider(
                StaticCredentialsProvider.create(AwsBasicCredentials.create("test-key", "test-secret")),
            ).build()

    private fun s3Client() =
        S3Client
            .builder()
            .region(Region.AP_NORTHEAST_2)
            .httpClientBuilder(UrlConnectionHttpClient.builder())
            .build()
}
