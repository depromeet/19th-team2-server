package com.depromeet.team2.mission.entity

enum class Mission(
    val id: String,
    val title: String,
    val description: String,
) {
    EXAMPLE_FOCUS("example_focus", "집중하기", "잠시 집중하는 미션"),
    EXAMPLE_BREATHE("example_breathe", "숨쉬기", "천천히 숨을 고르는 미션"),
    ;

    init {
        require(id.isNotBlank() && title.isNotBlank() && description.isNotBlank()) {
            "Mission IDs, titles, and descriptions must be non-blank"
        }
    }
}
