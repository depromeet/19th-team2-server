package com.depromeet.team2.member.storage

import com.depromeet.team2.member.dto.PresignedAvatarUpload
import software.amazon.awssdk.services.cloudfront.CloudFrontUtilities
import software.amazon.awssdk.services.cloudfront.utils.SigningHashAlgorithm
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.ChecksumMode
import software.amazon.awssdk.services.s3.model.S3Exception
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import java.security.PrivateKey
import java.time.Duration
import java.time.Instant
import java.util.UUID

class S3AvatarStorage(
    private val s3: S3Client,
    private val presigner: S3Presigner,
    private val bucket: String,
    private val baseUrl: String,
    private val publicKeyId: String,
    private val signingKey: PrivateKey,
) : AvatarStorage {
    private val cloudFront = CloudFrontUtilities.create()

    override fun presignUpload(
        id: UUID,
        contentLength: Long,
        checksumSha256: String,
        validity: Duration,
    ): PresignedAvatarUpload {
        val signed =
            presigner.presignPutObject { request ->
                request.signatureDuration(validity).putObjectRequest {
                    it
                        .bucket(bucket)
                        .key(objectKey(id))
                        .contentType("image/jpeg")
                        .contentLength(contentLength)
                        .checksumSHA256(checksumSha256)
                        .cacheControl(CACHE_CONTROL)
                        .ifNoneMatch("*")
                }
            }
        return PresignedAvatarUpload(
            signed.url().toString(),
            signed.signedHeaders().filterKeys { it != "host" }.mapValues { it.value.single() },
            signed.expiration(),
        )
    }

    override fun matchesUpload(
        id: UUID,
        contentLength: Long,
        checksumSha256: String,
    ): Boolean? =
        try {
            val head = s3.headObject { it.bucket(bucket).key(objectKey(id)).checksumMode(ChecksumMode.ENABLED) }
            head.contentLength() == contentLength && head.contentType() == "image/jpeg" &&
                head.checksumSHA256() == checksumSha256 && head.cacheControl() == CACHE_CONTROL &&
                head.contentEncoding().isNullOrEmpty()
        } catch (error: S3Exception) {
            if (!objectMissing(id, error)) throw error
            null
        }

    override fun readJpegHeader(id: UUID): ByteArray? =
        try {
            s3
                .getObjectAsBytes {
                    it
                        .bucket(bucket)
                        .key(objectKey(id))
                        .range("bytes=0-${AvatarJpeg.MAX_HEADER_BYTES - 1}")
                }.asByteArray()
        } catch (error: S3Exception) {
            if (!objectMissing(id, error)) throw error
            null
        }

    override fun signedUrl(
        id: UUID,
        expiresAt: Instant,
    ): String =
        cloudFront
            .getSignedUrlWithCannedPolicy {
                it
                    .resourceUrl("$baseUrl/${objectKey(id)}")
                    .keyPairId(publicKeyId)
                    .privateKey(signingKey)
                    .expirationDate(expiresAt)
                    .hashAlgorithm(SigningHashAlgorithm.SHA256)
            }.url()

    override fun delete(id: UUID) {
        s3.deleteObject { it.bucket(bucket).key(objectKey(id)) }
    }

    override fun uploadsBefore(cutoff: Instant): Sequence<UUID> =
        s3
            .listObjectsV2Paginator { it.bucket(bucket).prefix(UPLOADS_PREFIX) }
            .contents()
            .asSequence()
            .filter { !it.lastModified().isAfter(cutoff) }
            .mapNotNull {
                val suffix = it.key().removePrefix(UPLOADS_PREFIX)
                runCatching { UUID.fromString(suffix) }.getOrNull()?.takeIf { id -> suffix == id.toString() }
            }

    private fun objectKey(id: UUID) = "$UPLOADS_PREFIX$id"

    private fun objectMissing(
        id: UUID,
        error: S3Exception,
    ): Boolean {
        if (error.statusCode() == 404) return true
        if (error.statusCode() != 403) return false
        // 접두사로 제한된 ListBucket 권한에서는 존재하지 않는 객체의 HEAD도 403을 반환할 수 있다.
        val key = objectKey(id)
        return s3.listObjectsV2 { it.bucket(bucket).prefix(key).maxKeys(1) }.contents().none { it.key() == key }
    }

    companion object {
        private const val UPLOADS_PREFIX = "avatars/uploads/"
        private const val CACHE_CONTROL = "max-age=0, s-maxage=900, must-revalidate"
    }
}
