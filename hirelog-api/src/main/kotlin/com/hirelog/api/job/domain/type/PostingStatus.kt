package com.hirelog.api.job.domain.type

import java.time.LocalDate

/**
 * 공고 모집 상태 (DB 제약 ck_job_summary_posting_status 와 같은 목록)
 *
 * OPEN   : 모집 중. 마감일이 지났는지는 조회할 때 판정
 * CLOSED : 채용 사이트에서 마감을 확인함
 */
enum class PostingStatus {
    OPEN,
    CLOSED,
    ;

    fun isClosedOn(
        today: LocalDate,
        closedDate: LocalDate?,
    ): Boolean = this == CLOSED || closedDate?.isBefore(today) == true
}
