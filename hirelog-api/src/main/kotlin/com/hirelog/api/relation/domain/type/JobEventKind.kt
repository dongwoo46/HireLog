package com.hirelog.api.relation.domain.type

/** 공고를 두고 일어난 일 */
enum class JobEventKind {
    SHOWN,
    OPENED,
    SOURCE_OPENED,

    // 아래 둘은 평점을 저장하는 쪽만 남김
    RATED,
    RATING_CLEARED,
}
