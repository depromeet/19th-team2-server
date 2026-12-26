package com.depromeet.team2.global.config

import io.micrometer.observation.ObservationPredicate
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.server.observation.ServerRequestObservationContext

@Configuration(proxyBeanMethods = false)
class ObservationConfig {
    @Bean
    fun untracedPathPredicate() =
        ObservationPredicate { _, context ->
            val uri = (context as? ServerRequestObservationContext)?.carrier?.requestURI
            uri == null || UNTRACED_PATH_PREFIXES.none(uri::startsWith)
        }

    companion object {
        private val UNTRACED_PATH_PREFIXES = listOf("/actuator", "/livez", "/readyz")
    }
}
