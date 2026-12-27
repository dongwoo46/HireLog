package com.hirelog.api.job.infra.persistence.opensearch

import com.hirelog.api.job.application.summary.query.DeadlineFilter
import com.hirelog.api.job.application.summary.query.JobRegion
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.infra.persistence.opensearch.JobSummaryIndexConstants.Fields
import org.opensearch.client.json.JsonData
import org.opensearch.client.opensearch._types.FieldValue
import org.opensearch.client.opensearch._types.query_dsl.Query
import java.time.LocalDate

/** 연차, 지역, 마감일, 공고 번호, 기술 겹침 조건을 검색식으로 옮김 */
internal object PostingConditionClauses {
    private const val CLOSING_SOON_DAYS = 7L

    // OpenSearch 의 terms 는 기본 65,536개까지만 받음
    private const val MAX_TERMS = 65_536

    fun of(query: JobSummarySearchQuery): List<Query> =
        listOfNotNull(
            query.years?.let(::years),
            query.memberYears?.let(::years),
            query.regions?.let(::regions),
            query.deadline?.let(::deadline),
            query.postingIds.include?.let(::ids),
            query.postingIds.exclude
                .takeIf { it.isNotEmpty() }
                ?.let { not(ids(it)) },
            query.skills?.let(::skills),
            upcoming().takeIf { query.sortBy == JobSummarySearchQuery.SortBy.DEADLINE_ASC },
        )

    /** 값이 없는 공고가 남도록 맞지 않는 공고를 뺌. 빈 범위는 내 연차를 모르는 회원 */
    private fun years(years: IntRange): Query =
        if (years.isEmpty()) {
            nothing()
        } else {
            not(
                Query.of { q -> q.range { it.field(Fields.MIN_YEARS).gt(JsonData.of(years.last)) } },
                Query.of { q -> q.range { it.field(Fields.MAX_YEARS).lt(JsonData.of(years.first)) } },
            )
        }

    private fun regions(regions: List<JobRegion>): Query =
        anyOf(
            regions.map { region ->
                when (region) {
                    JobRegion.SEOUL -> Query.of { q -> q.prefix { it.field(Fields.LOCATION).value("서울") } }
                    JobRegion.GYEONGGI -> Query.of { q -> q.prefix { it.field(Fields.LOCATION).value("경기") } }
                    JobRegion.REMOTE -> Query.of { q -> q.term { it.field(Fields.IS_REMOTE).value(FieldValue.of(true)) } }
                }
            },
        )

    private fun deadline(deadline: DeadlineFilter): Query =
        when (deadline) {
            DeadlineFilter.WITHIN_7_DAYS -> {
                val last = LocalDate.now().plusDays(CLOSING_SOON_DAYS)
                Query.of { q ->
                    q.range {
                        it.field(Fields.CLOSED_DATE).gte(JsonData.of(LocalDate.now().toString())).lte(JsonData.of(last.toString()))
                    }
                }
            }

            DeadlineFilter.OPEN_ENDED -> {
                not(Query.of { q -> q.exists { it.field(Fields.CLOSED_DATE) } })
            }
        }

    private fun upcoming(): Query = Query.of { q -> q.range { it.field(Fields.CLOSED_DATE).gte(JsonData.of(LocalDate.now().toString())) } }

    private fun ids(ids: Set<Long>): Query =
        anyOf(
            ids.chunked(MAX_TERMS).map { part ->
                Query.of { q -> q.terms { it.field(Fields.ID).terms { t -> t.value(part.map(FieldValue::of)) } } }
            },
        )

    private fun skills(skills: List<String>): Query {
        // 조건이 없는 bool 은 전체와 맞음
        if (skills.isEmpty()) return nothing()
        return Query.of { q ->
            q.bool { bool ->
                skills.forEach { skill ->
                    bool.should { it.term { t -> t.field(Fields.TECH_STACK_PARSED).value(FieldValue.of(skill)).caseInsensitive(true) } }
                }
                bool.minimumShouldMatch(JobSummarySearchQuery.MIN_SKILL_MATCHES.toString())
            }
        }
    }

    private fun nothing(): Query = Query.of { q -> q.matchNone { it } }

    private fun anyOf(queries: List<Query>): Query = Query.of { q -> q.bool { it.should(queries).minimumShouldMatch("1") } }

    private fun not(vararg queries: Query): Query = Query.of { q -> q.bool { it.mustNot(queries.toList()) } }
}
