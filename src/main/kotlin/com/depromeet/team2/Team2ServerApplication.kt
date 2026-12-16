package com.depromeet.team2

import com.depromeet.team2.global.config.SEOUL_TIME_ZONE_ID
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import java.util.TimeZone

@SpringBootApplication
class Team2ServerApplication

fun main(args: Array<String>) {
    TimeZone.setDefault(TimeZone.getTimeZone(SEOUL_TIME_ZONE_ID))
    runApplication<Team2ServerApplication>(*args)
}
