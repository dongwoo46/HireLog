package com.hirelog.api.company.infra.persistence.jdbc

import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.port.CompanySourceRecord
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.sql.ResultSet

/**
 * 수집기(Python)만 쓰는 테이블이라 엔티티 없이 읽음
 *
 * 공고 주소, 회사 번호, 출처가 모두 UNIQUE 라 회사 하나의 출처는 최대 한 행씩
 */
@Component
class CompanyInfoJdbcQuery(
    private val jdbcTemplate: JdbcTemplate,
) : CompanyInfoQuery {
    companion object {
        private const val COLLECTED = """
            EXISTS (SELECT 1 FROM company_source_data data
                     WHERE data.company_profile_id = profile.id
                       AND data.source = 'WANTED' AND data.status = 'FETCHED')
        """
        private const val FIND_BY_POSTING_SQL = """
            SELECT profile.id, profile.name
              FROM crawl_candidate candidate
              JOIN company_profile profile
                ON profile.platform = candidate.platform
               AND profile.external_id = candidate.detail #>> '{payload,company,company_id}'
             WHERE candidate.url = ? AND $COLLECTED
        """

        // 국민연금에서 고른 우리 회사(CHOSEN)는 원티드가 없음. 목록과 검색에는 넣지 않음
        private const val FIND_BY_ID_SQL = """
            SELECT profile.id, profile.name FROM company_profile profile
             WHERE profile.id = ? AND EXISTS (SELECT 1 FROM company_source_data data
                     WHERE data.company_profile_id = profile.id
                       AND data.source IN ('WANTED', 'CHOSEN') AND data.status = 'FETCHED')
        """

        // 검색어의 % 와 _ 도 글자 그대로 비교하려고 LIKE 대신 position 사용
        private const val NAME_FILTER = "position(lower(?) IN lower(profile.name)) > 0 AND $COLLECTED"
        private const val FIND_PAGE_SQL = """
            SELECT profile.id, profile.name FROM company_profile profile
             WHERE $NAME_FILTER
             ORDER BY profile.name, profile.id LIMIT ? OFFSET ?
        """
        private const val COUNT_SQL = "SELECT count(*) FROM company_profile profile WHERE $NAME_FILTER"

        // 거른 목록도 거르지 않은 목록과 같은 순서(DB 정렬 규칙)
        private const val FIND_ALL_SQL = """
            SELECT profile.id, profile.name FROM company_profile profile
             WHERE $COLLECTED ORDER BY profile.name, profile.id
        """
        private const val FIND_BY_IDS_SQL = """
            SELECT profile.id, profile.name FROM company_profile profile
             WHERE profile.id = ANY(?) AND $COLLECTED ORDER BY profile.name, profile.id
        """
        private const val POSTING_COMPANY = """
              FROM job_summary summary
              JOIN crawl_candidate candidate ON candidate.url = summary.source_url
              JOIN company_profile profile
                ON profile.platform = candidate.platform
               AND profile.external_id = candidate.detail #>> '{payload,company,company_id}'
        """
        private const val FIND_BY_POSTING_IDS_SQL =
            "SELECT summary.id AS posting_id, profile.id, profile.name $POSTING_COMPANY WHERE summary.id = ANY(?) AND $COLLECTED"
        private const val FIND_POSTING_IDS_SQL = "SELECT summary.id $POSTING_COMPANY WHERE profile.id = ANY(?)"
    }

    override fun findByPostingUrl(postingUrl: String): CompanyRecord? = findRecords(FIND_BY_POSTING_SQL, postingUrl).singleOrNull()

    override fun findById(id: Long): CompanyRecord? = findRecords(FIND_BY_ID_SQL, id).singleOrNull()

    override fun findPage(
        name: String?,
        page: Int,
        size: Int,
    ): List<CompanyRecord> = findRecords(FIND_PAGE_SQL, name.orEmpty(), size, page.toLong() * size)

    override fun count(name: String?): Long = jdbcTemplate.queryForObject(COUNT_SQL, Long::class.java, name.orEmpty()) ?: 0

    override fun findByIds(ids: Collection<Long>): List<CompanyRecord> =
        if (ids.isEmpty()) {
            emptyList()
        } else {
            withSources(
                jdbcTemplate.queryByIds(FIND_BY_IDS_SQL, ids) {
                    it.getLong("id") to
                        it.getString("name")
                },
            )
        }

    override fun findAll(): List<CompanyRecord> = findRecords(FIND_ALL_SQL)

    override fun findByPostingIds(postingIds: Collection<Long>): Map<Long, CompanyRecord> {
        if (postingIds.isEmpty()) return emptyMap()
        val names = mutableMapOf<Long, String>()
        val companyIds =
            jdbcTemplate
                .queryByIds(FIND_BY_POSTING_IDS_SQL, postingIds) { row ->
                    names[row.getLong("id")] = row.getString("name")
                    row.getLong("posting_id") to row.getLong("id")
                }.toMap()
        val sources = if (names.isEmpty()) emptyMap() else jdbcTemplate.findSources(names.keys)
        return companyIds.mapValues { (_, id) -> CompanyRecord(id, names.getValue(id), sources[id].orEmpty()) }
    }

    override fun findPostingIds(companyIds: Collection<Long>): List<Long> =
        if (companyIds.isEmpty()) emptyList() else jdbcTemplate.queryByIds(FIND_POSTING_IDS_SQL, companyIds) { it.getLong("id") }

    private fun findRecords(
        sql: String,
        vararg params: Any,
    ): List<CompanyRecord> = withSources(jdbcTemplate.query(sql, { row, _ -> row.getLong("id") to row.getString("name") }, *params))

    private fun withSources(companies: List<Pair<Long, String>>): List<CompanyRecord> {
        if (companies.isEmpty()) return emptyList()
        val sources = jdbcTemplate.findSources(companies.map { it.first })
        return companies.map { (id, name) -> CompanyRecord(id, name, sources[id].orEmpty()) }
    }
}

private const val FIND_SOURCES_SQL = """
    SELECT company_profile_id, source, status, payload::text AS payload, last_error, fetched_at
      FROM company_source_data WHERE company_profile_id = ANY(?)
"""

private fun <T> JdbcTemplate.queryByIds(
    sql: String,
    ids: Collection<Long>,
    read: (ResultSet) -> T,
): List<T> =
    query(
        { connection ->
            connection.prepareStatement(sql).apply { setArray(1, connection.createArrayOf("bigint", ids.toTypedArray())) }
        },
        { row, _ -> read(row) },
    )

private fun JdbcTemplate.findSources(ids: Collection<Long>): Map<Long, List<CompanySourceRecord>> =
    queryByIds(FIND_SOURCES_SQL, ids) { row ->
        row.getLong("company_profile_id") to
            CompanySourceRecord(
                source = row.getString("source"),
                status = row.getString("status"),
                payload = row.getString("payload"),
                reason = row.getString("last_error"),
                fetchedAt = row.getTimestamp("fetched_at")?.toLocalDateTime(),
            )
    }.groupBy({ it.first }, { it.second })
