package com.hirelog.api.company.infra.persistence.opensearch

import com.hirelog.api.company.application.port.CompanySearchCriteria
import org.opensearch.client.json.JsonData
import org.opensearch.client.opensearch._types.FieldValue
import org.opensearch.client.opensearch._types.query_dsl.Query

private const val EXACT_BOOST = 1_000f
private const val PREFIX_BOOST = 500f
private const val CONTAINS_BOOST = 100f
private const val MIN_TEXT_LENGTH = 2

internal fun companyQuery(
    keyword: String,
    criteria: CompanySearchCriteria,
): Query =
    Query.of { q ->
        q.bool { bool ->
            if (keyword.isNotEmpty()) bool.should(keywordClauses(keyword)).minimumShouldMatch("1")
            bool.filter(filterClauses(criteria))
        }
    }

/** 이름이 똑같음, 이름이 그 글자로 시작, 이름에 들어 있음, 회사 정보에 들어 있음 순서 */
private fun keywordClauses(keyword: String): List<Query> {
    val key = companyNameKey(keyword)
    val byName =
        if (key.isEmpty()) {
            emptyList()
        } else {
            listOf(
                Query.of { q -> q.term { it.field(CompanyFields.NAME_KEYS).value(FieldValue.of(key)).boost(EXACT_BOOST) } },
                Query.of { q -> q.prefix { it.field(CompanyFields.NAME_KEYS).value(key).boost(PREFIX_BOOST) } },
                // key 는 글자와 숫자만 남아 와일드카드 기호가 없음
                Query.of { q -> q.wildcard { it.field(CompanyFields.NAME_KEYS).value("*$key*").boost(CONTAINS_BOOST) } },
            )
        }
    if (keyword.length < MIN_TEXT_LENGTH) return byName.ifEmpty { listOf(matchNothing()) }
    return byName + Query.of { q -> q.matchPhrase { it.field(CompanyFields.TEXT).query(keyword) } }
}

private fun matchNothing(): Query = Query.of { q -> q.matchNone { it } }

private fun filterClauses(criteria: CompanySearchCriteria): List<Query> =
    listOfNotNull(
        criteria.industry?.let { value -> Query.of { q -> q.term { it.field(CompanyFields.INDUSTRY).value(FieldValue.of(value)) } } },
        anyRange(CompanyFields.EMPLOYEES, criteria.employees),
        anyRange(CompanyFields.SALES, criteria.sales),
        criteria.minSalary?.takeIf { it > 0 }?.let { anyRange(CompanyFields.SALARY, listOf(it..Long.MAX_VALUE)) },
    )

private fun anyRange(
    field: String,
    ranges: List<LongRange>,
): Query? {
    if (ranges.isEmpty()) return null
    val clauses =
        ranges.map { range ->
            Query.of { q -> q.range { it.field(field).gte(JsonData.of(range.first)).lte(JsonData.of(range.last)) } }
        }
    return Query.of { q -> q.bool { it.should(clauses).minimumShouldMatch("1") } }
}
