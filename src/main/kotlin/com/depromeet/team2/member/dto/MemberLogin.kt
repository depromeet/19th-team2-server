package com.depromeet.team2.member.dto

/** 계정의 로그인 수단. 소셜 계정이면 issuer 가 provider(예: kakao), subject 가 그 provider 의 회원번호 */
class MemberLogin(
    val loginIssuer: String,
    val loginSubject: String,
)
