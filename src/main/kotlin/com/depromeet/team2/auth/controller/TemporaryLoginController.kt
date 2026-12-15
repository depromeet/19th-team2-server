package com.depromeet.team2.auth.controller

import com.depromeet.team2.auth.config.TEMPORARY_LOGIN_PATH
import com.depromeet.team2.auth.dto.TemporaryLoginRequest
import com.depromeet.team2.auth.dto.TemporaryLoginResponse
import com.depromeet.team2.auth.service.TemporaryLoginService
import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.global.payload.SuccessCode
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
@Tag(name = "인증")
class TemporaryLoginController(
    private val logins: TemporaryLoginService,
) {
    @PostMapping(TEMPORARY_LOGIN_PATH)
    @Operation(summary = "임시 코드로 로그인")
    fun login(
        @RequestBody request: TemporaryLoginRequest,
    ): ResponseEntity<ApiResponse<TemporaryLoginResponse>> =
        ApiResponse.of(SuccessCode.OK, logins.login(request.code)) {
            it.setCacheControl(CacheControl.noStore())
        }
}
