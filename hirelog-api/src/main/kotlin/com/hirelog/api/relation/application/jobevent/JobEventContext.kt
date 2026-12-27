package com.hirelog.api.relation.application.jobevent

import com.fasterxml.jackson.annotation.JsonInclude
import com.hirelog.api.relation.domain.model.JobRating
import com.hirelog.api.relation.domain.type.JobScreen

/** 행동이 일어난 상황. 학습할 때만 읽음 */
@JsonInclude(JsonInclude.Include.NON_NULL)
data class JobEventContext(
    val screen: JobScreen? = null,
    /** 목록에서 몇 번째였는지. 0부터 */
    val position: Int? = null,
    val sortBy: String? = null,
    /** 목록의 검색 조건이 있었는지 */
    val filtered: Boolean? = null,
    val rating: JobRating? = null,
)
