package com.depromeet.team2.member.storage

import org.junit.jupiter.api.Test
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import java.net.URI
import java.security.KeyPairGenerator
import java.security.Signature
import java.time.Instant
import java.util.Base64
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class S3AvatarStorageTest {
    @Test
    fun `업로드 경로와 만료 시각을 CloudFront 공개 키로 검증할 수 있게 서명한다`() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val id = UUID.randomUUID()
        val expiresAt = Instant.parse("2026-12-15T15:15:00Z")
        val origin = "https://images.example.invalid"
        val resource = "$origin/avatars/uploads/$id"
        val url =
            S3Client
                .builder()
                .region(Region.AP_NORTHEAST_2)
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build()
                .use {
                    S3AvatarStorage(
                        it,
                        "unused-test-bucket",
                        origin,
                        "test-public-key",
                        keys.private,
                    ).signedUrl(id, expiresAt)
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
}
