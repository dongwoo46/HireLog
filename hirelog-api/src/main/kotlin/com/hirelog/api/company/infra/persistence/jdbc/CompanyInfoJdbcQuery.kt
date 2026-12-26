package com.hirelog.api.company.infra.persistence.jdbc

import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.port.CompanySourceRecord
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component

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
        private const val FIND_BY_ID_SQL = """
            SELECT profile.id, profile.name FROM company_profile profile WHERE profile.id = ? AND $COLLECTED
        """

        // 검색어의 % 와 _ 도 글자 그대로 비교하려고 LIKE 대신 position 사용
        private const val NAME_FILTER = "position(lower(?) IN lower(profile.name)) > 0 AND $COLLECTED"
        private const val FIND_PAGE_SQL = """
            SELECT profile.id, profile.name FROM company_profile profile
             WHERE $NAME_FILTER
             ORDER BY profile.name, profile.id LIMIT ? OFFSET ?
        """
        private const val COUNT_SQL = "SELECT count(*) FROM company_profile profile WHERE $NAME_FILTER"
        private const val FIND_SOURCES_SQL = """
            SELECT company_profile_id, source, status, payload::text AS payload, last_error, fetched_at
              FROM company_source_data WHERE company_profile_id = ANY(?)
        """
    }

    override fun findByPostingUrl(postingUrl: String): CompanyRecord? = findRecords(FIND_BY_POSTING_SQL, postingUrl).singleOrNull()

    override fun findById(id: Long): CompanyRecord? = findRecords(FIND_BY_ID_SQL, id).singleOrNull()

    override fun findPage(
        name: String?,
        page: Int,
        size: Int,
    ): List<CompanyRecord> = findRecords(FIND_PAGE_SQL, name.orEmpty(), size, page.toLong() * size)

    override fun count(name: String?): Long = jdbcTemplate.queryForObject(COUNT_SQL, Long::class.java, name.orEmpty()) ?: 0

    private fun findRecords(
        sql: String,
        vararg params: Any,
    ): List<CompanyRecord> {
        val companies = jdbcTemplate.query(sql, { row, _ -> row.getLong("id") to row.getString("name") }, *params)
        if (companies.isEmpty()) return emptyList()
        val sources = findSources(companies.map { it.first })
        return companies.map { (id, name) -> CompanyRecord(id, name, sources[id].orEmpty()) }
    }

    private fun findSources(ids: List<Long>): Map<Long, List<CompanySourceRecord>> =
        jdbcTemplate
            .query(
                { connection ->
                    connection.prepareStatement(FIND_SOURCES_SQL).apply {
                        setArray(1, connection.createArrayOf("bigint", ids.toTypedArray()))
                    }
                },
                { row, _ ->
                    row.getLong("company_profile_id") to
                        CompanySourceRecord(
                            source = row.getString("source"),
                            status = row.getString("status"),
                            payload = row.getString("payload"),
                            reason = row.getString("last_error"),
                            fetchedAt = row.getTimestamp("fetched_at")?.toLocalDateTime(),
                        )
                },
            ).groupBy({ it.first }, { it.second })
}
