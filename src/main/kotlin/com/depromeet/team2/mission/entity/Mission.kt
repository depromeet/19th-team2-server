package com.depromeet.team2.mission.entity

enum class Mission(
    val id: String,
    val title: String,
) {
    SINGING("singing", "싱잉볼 두드리기"),
    CAT("cat", "고양이 쓰다듬기"),
    POP("pop", "뽁뽁이 터트리기"),
    TREE("tree", "트리 꾸미기"),
    ;

    init {
        require(id.isNotBlank() && title.isNotBlank()) {
            "Mission IDs and titles must be non-blank"
        }
    }
}
