package com.depromeet.team2.auth.controller

import com.depromeet.team2.auth.config.TEMPORARY_LOGIN_PATH
import com.depromeet.team2.auth.dto.TemporaryLoginRequest
import com.depromeet.team2.auth.dto.TemporaryLoginResponse
import com.depromeet.team2.auth.service.TemporaryLoginService
import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.global.payload.SuccessCode
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
class TemporaryLoginController(
    private val logins: TemporaryLoginService,
) {
    @PostMapping(TEMPORARY_LOGIN_PATH)
    fun login(
        @RequestBody request: TemporaryLoginRequest,
    ): ResponseEntity<ApiResponse<TemporaryLoginResponse>> =
        ApiResponse.of(SuccessCode.OK, logins.login(request.code)) {
            it.setCacheControl(CacheControl.noStore())
        }
}
