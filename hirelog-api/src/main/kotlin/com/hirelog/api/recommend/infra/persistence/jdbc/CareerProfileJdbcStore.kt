package com.hirelog.api.recommend.infra.persistence.jdbc

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.recommend.application.profile.CareerProfileStatusView
import com.hirelog.api.recommend.application.profile.port.CareerProfileStore
import com.hirelog.api.recommend.domain.CareerProfile
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class CareerProfileJdbcStore(
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : CareerProfileStore {
    companion object {
        private const val FIND_SQL = "SELECT created_on, uploaded_at FROM member_career_profile WHERE member_id = ?"
        private const val REPLACE_SQL = """
            INSERT INTO member_career_profile
                (member_id, model, created_on, interest_work_vectors, interest_requirement_vectors, career_vectors,
                 topics, topic_classifier, interest_skills, uploaded_at)
            VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?)
            ON CONFLICT (member_id) DO UPDATE
               SET model = EXCLUDED.model, created_on = EXCLUDED.created_on,
                   interest_work_vectors = EXCLUDED.interest_work_vectors,
                   interest_requirement_vectors = EXCLUDED.interest_requirement_vectors,
                   career_vectors = EXCLUDED.career_vectors, topics = EXCLUDED.topics,
                   topic_classifier = EXCLUDED.topic_classifier, interest_skills = EXCLUDED.interest_skills,
                   uploaded_at = EXCLUDED.uploaded_at
        """
    }

    override fun findStatus(memberId: Long): CareerProfileStatusView? =
        jdbcTemplate
            .query(FIND_SQL, { row, _ ->
                CareerProfileStatusView(row.getDate("created_on").toLocalDate(), row.getTimestamp("uploaded_at").toLocalDateTime())
            }, memberId)
            .singleOrNull()

    override fun replace(
        memberId: Long,
        profile: CareerProfile,
    ) {
        jdbcTemplate.update(
            REPLACE_SQL,
            memberId,
            profile.model,
            profile.createdOn,
            profile.vectors.interestWork,
            profile.vectors.interestRequirement,
            profile.vectors.career,
            objectMapper.writeValueAsString(profile.topics),
            objectMapper.writeValueAsString(profile.classifier),
            objectMapper.writeValueAsString(profile.skills),
            LocalDateTime.now(),
        )
    }
}
