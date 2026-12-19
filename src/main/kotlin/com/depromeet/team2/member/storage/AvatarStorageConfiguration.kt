package com.depromeet.team2.member.storage

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import software.amazon.awssdk.services.ssm.SsmClient
import software.amazon.awssdk.services.ssm.model.ParameterType
import java.net.URI
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.util.Base64

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "app.member.avatar-uploads", name = ["enabled"], havingValue = "true")
class AvatarStorageConfiguration(
    @Value("\${app.member.avatar-uploads.region}") region: String,
    @Value("\${app.member.avatar-uploads.bucket}") private val bucket: String,
    @Value("\${app.member.avatar-uploads.base-url}") baseUrl: URI,
    @Value("\${app.member.avatar-uploads.public-key-id}") private val publicKeyId: String,
    @Value("\${app.member.avatar-uploads.signing-key-parameter}") private val signingKeyParameter: String,
) {
    private val awsRegion = Region.of(region)
    private val cloudFrontUrl = baseUrl.toString().trimEnd('/')
    private val timeouts =
        ClientOverrideConfiguration
            .builder()
            .apiCallTimeout(Duration.ofSeconds(20))
            .apiCallAttemptTimeout(Duration.ofSeconds(8))
            .build()

    init {
        require(bucket.isNotBlank() && publicKeyId.isNotBlank() && signingKeyParameter.isNotBlank()) {
            "Avatar uploads require a bucket, CloudFront public key ID, and signing key parameter name"
        }
        require(
            baseUrl.scheme == "https" && baseUrl.host != null && baseUrl.rawUserInfo == null &&
                baseUrl.rawQuery == null && baseUrl.rawFragment == null && baseUrl.path.orEmpty() in setOf("", "/"),
        ) { "The avatar base URL must be an HTTPS origin" }
    }

    @Bean
    fun avatarS3Client(): S3Client =
        S3Client
            .builder()
            .region(awsRegion)
            .httpClientBuilder(UrlConnectionHttpClient.builder())
            .overrideConfiguration(timeouts)
            .build()

    @Bean
    fun avatarS3Presigner(): S3Presigner = S3Presigner.builder().region(awsRegion).build()

    @Bean
    fun avatarStorage(
        s3: S3Client,
        presigner: S3Presigner,
    ): AvatarStorage = S3AvatarStorage(s3, presigner, bucket, cloudFrontUrl, publicKeyId, readSigningKey())

    private fun readSigningKey(): PrivateKey {
        val parameter =
            SsmClient
                .builder()
                .region(awsRegion)
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .overrideConfiguration(timeouts)
                .build()
                .use { ssm ->
                    ssm.getParameter { it.name(signingKeyParameter).withDecryption(true) }.parameter()
                }
        require(
            parameter.type() == ParameterType.SECURE_STRING,
        ) { "The avatar signing key must be an SSM SecureString" }
        val key =
            try {
                val encodedKey = Base64.getDecoder().decode(parameter.value())
                KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(encodedKey))
            } catch (_: IllegalArgumentException) {
                error("The avatar signing key must contain a Base64-encoded RSA PKCS#8 key")
            } catch (_: GeneralSecurityException) {
                error("The avatar signing key must contain a Base64-encoded RSA PKCS#8 key")
            }
        require(key is RSAPrivateKey && key.modulus.bitLength() == 2048) { "The avatar signing key must be RSA-2048" }
        return key
    }
}
