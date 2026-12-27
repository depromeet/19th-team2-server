package com.depromeet.team2.global.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

const val UTC_TIME_ZONE_ID = "UTC"

@Configuration(proxyBeanMethods = false)
class ClockConfiguration {
    @Bean
    fun clock(): Clock = Clock.systemUTC()
}
