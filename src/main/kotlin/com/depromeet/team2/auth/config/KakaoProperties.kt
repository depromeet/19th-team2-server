package com.depromeet.team2.auth.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.net.URI

@ConfigurationProperties("app.auth.kakao")
class KakaoProperties(
    appId: String,
    val baseUrl: URI,
) {
    /** 카카오 개발자 콘솔의 앱 ID. 로그인 토큰이 우리 앱에서 발급됐는지 비교한다. */
    val appId: Long =
        requireNotNull(appId.toLongOrNull()?.takeIf { it > 0 }) { "KAKAO_APP_ID must be a positive number" }

    init {
        // 카카오 토큰을 Authorization 헤더로 보내므로 평문(http) 전송을 막는다.
        require(baseUrl.scheme == "https" && baseUrl.host != null) { "Kakao base URL must be an HTTPS URL" }
    }
}
