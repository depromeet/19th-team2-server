package com.depromeet.team2.auth.config

import com.depromeet.team2.global.logging.MdcKeys
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.MDC
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.web.filter.OncePerRequestFilter

// 빈으로 등록하면 서블릿 필터로도 한 번 더 걸린다. userId 는 MdcContextFilter 가 지운다.
class UserIdMdcFilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val authentication = SecurityContextHolder.getContext().authentication
        if (authentication is JwtAuthenticationToken) {
            MDC.put(MdcKeys.USER_ID, authentication.name)
        }
        filterChain.doFilter(request, response)
    }
}
