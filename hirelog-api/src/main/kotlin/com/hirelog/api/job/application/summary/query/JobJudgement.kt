package com.hirelog.api.job.application.summary.query

/** 내 기준과 공고를 견준 근거. 점수로 합치지 않고, 견줄 값이 없으면 null */
data class JobJudgement(
    /** 공고 기술 중 내가 쓰는 것 */
    val matchedSkills: List<String>,
    /** 0 이면 맞음, 음수면 모자란 연차, 양수면 상한을 넘은 연차 */
    val yearsGap: Int?,
    /** 원하는 도메인이면 true, 피하고 싶은 도메인이면 false */
    val wantedDomain: Boolean?,
    /** 이 회사 평균 연봉에서 내 비교 연봉을 뺀 값(원) */
    val salaryDiff: Long?,
    /** 지금 회사의 몇 배인지 */
    val employeesRatio: Double?,
    val salesRatio: Double?,
)
