package com.depromeet.team2.global.logging

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.MDC
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.util.UUID

// 인증 실패 로그에도 상관키가 붙도록 Spring Security 필터보다 먼저 실행한다.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class MdcContextFilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val traceId = resolveTraceId(request.getHeader(TRACE_ID_HEADER))
        response.setHeader(TRACE_ID_HEADER, traceId)
        MDC.put(MdcKeys.TRACE_ID, traceId)
        MDC.put(MdcKeys.ENDPOINT, request.requestURI)
        MDC.put(MdcKeys.HTTP_METHOD, request.method)
        try {
            filterChain.doFilter(request, response)
        } finally {
            MDC.remove(MdcKeys.TRACE_ID)
            MDC.remove(MdcKeys.ENDPOINT)
            MDC.remove(MdcKeys.HTTP_METHOD)
            MDC.remove(MdcKeys.USER_ID)
        }
    }

    private fun resolveTraceId(fromHeader: String?): String =
        fromHeader?.takeIf(TRACE_ID_PATTERN::matches) ?: UUID.randomUUID().toString().replace("-", "")

    companion object {
        const val TRACE_ID_HEADER = "X-Trace-Id"

        private val TRACE_ID_PATTERN = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
