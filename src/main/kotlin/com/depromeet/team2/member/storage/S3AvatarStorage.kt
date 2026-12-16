package com.depromeet.team2.member.storage

import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.cloudfront.CloudFrontUtilities
import software.amazon.awssdk.services.cloudfront.utils.SigningHashAlgorithm
import software.amazon.awssdk.services.s3.S3Client
import java.security.PrivateKey
import java.time.Instant
import java.util.UUID

class S3AvatarStorage(
    private val s3: S3Client,
    private val bucket: String,
    private val baseUrl: String,
    private val publicKeyId: String,
    private val signingKey: PrivateKey,
) : AvatarStorage {
    private val cloudFront = CloudFrontUtilities.create()

    override fun put(
        id: UUID,
        jpeg: ByteArray,
    ) {
        s3.putObject(
            {
                it
                    .bucket(bucket)
                    .key(objectKey(id))
                    .contentType("image/jpeg")
                    .cacheControl("no-store")
            },
            RequestBody.fromBytes(jpeg),
        )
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

    companion object {
        private const val UPLOADS_PREFIX = "avatars/uploads/"
    }
}
