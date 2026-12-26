package com.hirelog.api.company.application.port

import java.time.LocalDateTime

interface CompanyInfoQuery {

    /** 공고 주소로 찾은 회사의 원티드 원본. 아직 모으지 않았으면 null */
    fun findWantedByPostingUrl(postingUrl: String): CompanyRawData?
}

/** 수집기(Python)가 저장한 원본 JSON */
data class CompanyRawData(val payload: String, val fetchedAt: LocalDateTime)
