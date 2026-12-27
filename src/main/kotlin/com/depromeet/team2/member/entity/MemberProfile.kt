package com.depromeet.team2.member.entity

import com.depromeet.team2.global.entity.BaseTimeEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table

@Entity
@Table(name = "member_profiles")
class MemberProfile(
    @Id
    val accountId: Long,
    hourlyRateKrw: Long,
    nickname: String,
    avatarId: String,
) : BaseTimeEntity() {
    @Column(nullable = false)
    var hourlyRateKrw: Long = hourlyRateKrw
        protected set

    @Column(nullable = false)
    var nickname: String = nickname
        protected set

    @Column(nullable = false)
    var avatarId: String = avatarId
        protected set

    fun update(
        hourlyRateKrw: Long?,
        nickname: String?,
        avatarId: String?,
    ) {
        hourlyRateKrw?.let { this.hourlyRateKrw = it }
        nickname?.let { this.nickname = it }
        avatarId?.let { this.avatarId = it }
    }
}
