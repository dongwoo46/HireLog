package com.hirelog.api.career.application

enum class CareerKind { CAREER_LOG, INTEREST_POSTING, TOPIC_GAP, PROBLEM }

/** 파일 내용은 로그에 남지 않게 toString 에서 제외 */
data class CareerFile(
    val kind: CareerKind,
    val path: String,
    val content: String,
) {
    override fun toString() = "CareerFile(kind=$kind)"
}

/** sha256: 맥북이 계산한 본문 해시(소문자 16진수) */
data class CareerFileHash(
    val kind: CareerKind,
    val path: String,
    val sha256: String,
)

data class CareerFileRef(
    val kind: CareerKind,
    val path: String,
)

data class CareerSyncPlan(
    val upload: List<CareerFileRef>,
    val deleted: Int,
)
