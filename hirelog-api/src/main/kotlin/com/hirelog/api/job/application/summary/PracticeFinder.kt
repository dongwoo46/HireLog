package com.hirelog.api.job.application.summary

import com.hirelog.api.job.domain.type.TechPractice

/** 공고 글의 한 줄에서 찾은 개발 방식 */
data class FoundPractice(
    val practice: TechPractice,
    val sentence: String,
)

/**
 * 공고 글의 낱말로만 찾음. LLM 을 쓰지 않음
 *
 * 낱말이 없으면 안 하는 회사가 아니라 안 적은 것일 수 있어 «없음» 을 만들지 않음
 */
object PracticeFinder {
    private const val MAX_SCALE_SENTENCES = 3

    // 영문 낱말의 앞뒤 조건은 MSAccess, SPARKLING 속 글자를 빼는 것. 한글 조사는 붙어도 됨
    private val WORDS =
        mapOf(
            TechPractice.MSA to word("MSA|microservices?") + "|마이크로\\s?서비스",
            TechPractice.LARGE_TRAFFIC to
                "대용량\\s?(트래픽|데이터|처리|서비스|요청)|대규모\\s?(트래픽|서비스|시스템|데이터)|(대용량|높은|(?<!광)고)\\s?트래픽" +
                "|트래픽.{0,10}(처리|대응|분산)|동시성|동시\\s?접속",
            TechPractice.MESSAGE_QUEUE to
                word("Kafka|RabbitMQ|SQS|Pub/?Sub|event-driven") + "|카프카|메시지\\s?(큐|브로커)|이벤트\\s?(기반|드리븐)",
            TechPractice.CONTAINER_ORCHESTRATION to word("Kubernetes|k8s|EKS|GKE") + "|쿠버네티스|컨테이너\\s?오케스트레이션",
            TechPractice.REALTIME to
                word("WebSocket|Flink") + "|웹소켓|실시간(으로|\\s?(처리|데이터|스트리밍|통신|전송|알림|서비스))|스트리밍\\s?처리",
            TechPractice.DISTRIBUTED_STORAGE to word("Redis") + "|레디스|캐시(?!백)|캐싱|샤딩|분산\\s?(저장|DB|데이터베이스|시스템|처리|환경)",
            TechPractice.CI_CD to word("CI/?CD|GitHub Actions|Jenkins|Argo ?CD") + "|배포\\s?(자동화|파이프라인)",
            TechPractice.OBSERVABILITY to
                word("Prometheus|Grafana|Datadog|APM|observability") +
                "|(시스템|서비스|서버|인프라|성능|로그|장애|지표).{0,6}모니터링|모니터링\\s?(시스템|환경|도구|구축)|관측\\s?가능성|장애\\s?(대응|분석|탐지|복구)",
            TechPractice.TEST_AND_REVIEW to word("TDD|code review") + "|코드\\s?리뷰|(단위|유닛)\\s?테스트|테스트\\s?(코드|자동화)",
            TechPractice.DATA_PIPELINE to word("ETL|Airflow|Spark|data pipeline") + "|데이터\\s?(파이프라인|웨어하우스|레이크)",
        ).mapValues { Regex(it.value, RegexOption.IGNORE_CASE) }

    private val SCALE =
        Regex(
            "\\d[\\d,.]*\\s?(천만|백만|만|억)\\s?\\+?\\s?(건|명|MAU|DAU|요청|트랜잭션|사용자|유저|이용자|다운로드)" +
                "|(MAU|DAU|TPS|QPS)\\s?[:약]?\\s?\\d|\\d[\\d,.]*\\s?(TPS|QPS|RPS)" +
                "|(다운로드|사용자|가입자|이용자)\\s?\\d[\\d,.]*\\s?(천만|백만|만|억)",
            RegexOption.IGNORE_CASE,
        )

    private val SENTENCE_END = Regex("(?<=[.!?])\\s+")
    private val BULLET = Regex("^[\\s•·∙ㆍ*\\-–—■▪▶○●]+")

    private fun word(alternatives: String) = "(?<![A-Za-z])($alternatives)(?![A-Za-z])"

    /** 방식마다 처음 나온 줄 하나. 방식의 순서는 enum 순서 */
    fun find(texts: List<String>): List<FoundPractice> {
        val lines = linesOf(texts)
        return WORDS.mapNotNull { (practice, words) ->
            lines.firstOrNull(words::containsMatchIn)?.let { FoundPractice(practice, it) }
        }
    }

    /** 이용자 수와 처리량을 숫자로 적은 문장 */
    fun scaleSentences(texts: List<String>): List<String> =
        linesOf(texts).flatMap { it.split(SENTENCE_END) }.filter(SCALE::containsMatchIn).take(MAX_SCALE_SENTENCES)

    private fun linesOf(texts: List<String>): List<String> =
        texts.flatMap { it.lines() }.map { it.replace(BULLET, "").trim() }.filter { it.isNotEmpty() }
}
