package com.hirelog.api.incident.domain

/**
 * Spring 이 직접 올리는 장애 종류
 *
 * 수집기(Python)가 올리는 종류는 preprocess-pipeline/src/crawl/run_report.py 가 원본
 */
enum class IncidentKind(
    val source: String,
) {
    /** 세 번 시도해도 공고로 저장하지 못한 후보. 12시간마다 다시 시도하고 사람이 볼 때까지 열어 둠 */
    POSTING_STORE_FAILED("wanted-store"),

    /** 원문을 다시 읽은 결과를 공고에 반영하지 못함. 10분마다 다시 시도 */
    POSTING_UPDATE_FAILED("wanted-store"),

    /** 서버를 시작할 때 검색 색인을 준비하지 못함. 다음 시작 때 다시 시도하고 성공하면 닫음 */
    SEARCH_INDEX_INIT_FAILED("search-index"),

    /** 정해진 시각이 지나도 수집이 시작되지 않음 */
    CRAWL_NOT_STARTED("wanted-crawl"),

    /** 추천에 쓸 공고와 회사 값을 계산하지 못함. 매시 30분에 다시 시도하고 성공하면 닫음 */
    RECOMMEND_FEATURE_FAILED("recommend-feature"),

    /** «지금 계산» 을 수집기가 집어 가지 않거나 끝내지 못함. 밀린 요청이 없어지면 닫음 */
    RECOMMEND_REQUEST_DELAYED("recommend-request"),

    /** 맥북의 커리어 동기화가 7일 넘게 끝까지 되지 않음. 다시 되면 닫음 */
    CAREER_SYNC_STALLED("career-sync"),
}
