package com.hirelog.api.job.application.summary.query

/** 내 기준과 견줄 때 쓰는 공고 값. 검색 결과와 추천 계산이 함께 씀 */
interface JudgedPosting {
    val techStackParsed: List<String>?
    val companyDomain: String?
    val minYears: Int?
    val maxYears: Int?
}
