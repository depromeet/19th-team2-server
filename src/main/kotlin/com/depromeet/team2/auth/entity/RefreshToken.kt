package com.depromeet.team2.auth.entity

import com.depromeet.team2.global.entity.BaseTimeEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/** 로그인 세션(기기)마다 현재 유효한 토큰 하나. 토큰 원문은 저장하지 않고 SHA-256 해시만 둔다. */
@Entity
@Table(name = "refresh_tokens")
class RefreshToken(
    @Column(nullable = false)
    val accountId: Long,
    @Column(nullable = false)
    val sessionId: UUID,
    @Column(nullable = false, length = 64)
    val tokenHash: String,
    @Column(nullable = false)
    val expiresAt: Instant,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
) : BaseTimeEntity() {
    fun isExpired(now: Instant): Boolean = !expiresAt.isAfter(now)
}
