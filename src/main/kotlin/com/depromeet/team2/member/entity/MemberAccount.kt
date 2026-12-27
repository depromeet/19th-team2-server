package com.depromeet.team2.member.entity

import com.depromeet.team2.global.entity.BaseTimeEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

@Entity
@Table(name = "member_accounts")
class MemberAccount(
    @Column(nullable = false)
    val loginIssuer: String,
    @Column(nullable = false)
    val loginSubject: String,
    @Column(length = 64)
    val temporaryCodeHash: String? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
) : BaseTimeEntity()
