package com.depromeet.team2.global.logging

import io.micrometer.tracing.Tracer
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.MDC
import org.springframework.beans.factory.ObjectProvider
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.util.UUID

// 요청 trace 를 여는 ServerHttpObservationFilter(HIGHEST_PRECEDENCE + 1) 뒤, Spring Security 필터보다 앞에서 실행한다.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
class MdcContextFilter(
    private val tracer: ObjectProvider<Tracer>,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        // 트레이싱이 켜져 있으면 Micrometer 가 MDC traceId 를 넣고 지운다.
        val spanTraceId =
            tracer.ifAvailable
                ?.currentSpan()
                ?.context()
                ?.traceId()
                ?.takeIf { it.isNotBlank() }
        val traceId = spanTraceId ?: resolveTraceId(request.getHeader(TRACE_ID_HEADER))
        response.setHeader(TRACE_ID_HEADER, traceId)
        if (spanTraceId == null) MDC.put(MdcKeys.TRACE_ID, traceId)
        MDC.put(MdcKeys.ENDPOINT, request.requestURI)
        MDC.put(MdcKeys.HTTP_METHOD, request.method)
        try {
            filterChain.doFilter(request, response)
        } finally {
            if (spanTraceId == null) MDC.remove(MdcKeys.TRACE_ID)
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
