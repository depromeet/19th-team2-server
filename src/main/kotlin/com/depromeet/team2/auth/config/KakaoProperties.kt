package com.depromeet.team2.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.net.URI

@ConfigurationProperties("app.auth.kakao")
class KakaoProperties(
    appId: String,
    val adminKey: String,
    val baseUrl: URI,
) {
    val appId: Long =
        requireNotNull(appId.toLongOrNull()?.takeIf { it > 0 }) { "KAKAO_APP_ID must be a positive number" }

    init {
        require(adminKey.isNotBlank()) { "KAKAO_ADMIN_KEY is required" }
        require(baseUrl.scheme == "https" && baseUrl.host != null) { "Kakao base URL must be an HTTPS URL" }
    }
}
