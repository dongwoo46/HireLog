package com.hirelog.api.relation.application.memberjobsummary

import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.company.infra.persistence.jdbc.CompanyInfoJdbcQuery
import com.hirelog.api.job.application.crawl.CrawlCandidateStoreDbTest
import com.hirelog.api.job.application.crawl.CrawlCandidateSubmitService
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.job.domain.type.TechPractice
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestCommand
import com.hirelog.api.relation.application.jobevent.JobEvent
import com.hirelog.api.relation.application.jobevent.JobEventContext
import com.hirelog.api.relation.application.jobevent.JobEventWriteService
import com.hirelog.api.relation.application.jobpreference.JobPreference
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import com.hirelog.api.relation.application.memberjobsummary.port.MemberJobSummaryQuery
import com.hirelog.api.relation.application.memberjobsummary.port.RatingQueueQuery
import com.hirelog.api.relation.application.view.CreateMemberJobSummaryCommand
import com.hirelog.api.relation.domain.model.JobRating
import com.hirelog.api.relation.domain.type.ApplyIntent
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import com.hirelog.api.relation.domain.type.JobEventKind
import com.hirelog.api.relation.domain.type.JobScreen
import com.hirelog.api.relation.domain.type.MemberJobSummarySaveType
import com.hirelog.api.relation.domain.type.RatingAspect
import com.hirelog.api.relation.domain.type.RatingReason
import com.hirelog.api.relation.domain.type.RatingSource
import com.hirelog.api.testinfra.PostgresJpaTestBase
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DataJpaTest
@Import(
    CrawlCandidateStoreDbTest.StoreConfig::class,
    JobRatingWriteService::class,
    MemberJobSummaryWriteService::class,
    MemberJobSummaryReadService::class,
    JobSaveWriteService::class,
    CompanyInfoJdbcQuery::class,
    JobPreferenceService::class,
    JobEventWriteService::class,
)
@DisplayName("공고 평점, 회사 관심, 내 기준, 행동 기록 DB 테스트")
class JobRatingDbTest : PostgresJpaTestBase() {
    @Autowired
    private lateinit var ratings: JobRatingWriteService

    @Autowired
    private lateinit var saves: MemberJobSummaryWriteService

    @Autowired
    private lateinit var query: MemberJobSummaryQuery

    @Autowired
    private lateinit var queue: RatingQueueQuery

    @Autowired
    private lateinit var levelSaves: JobSaveWriteService

    @Autowired
    private lateinit var interests: CompanyInterestCommand

    @Autowired
    private lateinit var reads: MemberJobSummaryReadService

    @Autowired
    private lateinit var preferences: JobPreferenceService

    @Autowired
    private lateinit var events: JobEventWriteService

    @Autowired
    private lateinit var submitService: CrawlCandidateSubmitService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var entityManager: EntityManager

    private var jobId = 0L
    private var memberId = 0L

    @BeforeEach
    fun storePosting() {
        val candidateId =
            idOf(
                "INSERT INTO crawl_candidate (url, platform, brand_name, position_name, status, detail)" +
                    " VALUES ('https://www.wanted.co.kr/wd/1', 'WANTED', '예시회사', '백엔드 개발자', 'PENDING', ?::jsonb) RETURNING id",
                javaClass.getResource("/crawl/wanted_detail.json")!!.readText(),
            )
        submitService.submit(candidateId)
        flush()
        jobId = idOf("SELECT id FROM job_summary")
        memberId = insertMember("a")
    }

    private fun insertMember(name: String): Long =
        idOf(
            "INSERT INTO member (email, username, role, status, created_at, updated_at, version)" +
                " VALUES (?, ?, 'USER', 'ACTIVE', now(), now(), 0) RETURNING id",
            "$name@example.com",
            name,
        )

    private fun idOf(
        sql: String,
        vararg args: Any,
    ): Long = jdbc.queryForObject(sql, Long::class.java, *args)!!

    private fun flush() {
        entityManager.flush()
        entityManager.clear()
    }

    private fun rate(rating: JobRating) {
        ratings.rate(memberId, jobId, rating)
        flush()
    }

    private fun row(posting: Long = jobId): Map<String, Any?> =
        jdbc.queryForMap("SELECT * FROM member_job_summary WHERE member_id = ? AND job_summary_id = ?", memberId, posting)

    private fun kinds(): List<String> = jdbc.queryForList("SELECT kind FROM member_job_event ORDER BY id", String::class.java)

    private fun listedCount(): Int =
        query
            .findMySummaries(memberId, null, null, null, null, 0, 20)
            .items
            .size

    @Test
    @DisplayName("저장하지 않은 공고에 매긴 평점은 저장 목록에 섞이지 않는다")
    fun keepsRatedPostingOutOfSavedList() {
        rate(
            JobRating(
                total = 4,
                aspects = mapOf(RatingAspect.WORK to 2, RatingAspect.PAY to 5),
                reasons = mapOf(RatingAspect.WORK to listOf(RatingReason.MOSTLY_OPERATION)),
                applyIntent = ApplyIntent.CONSIDER,
                note = "메모",
            ),
        )

        val row = row()
        assertThat((row["fit_rating"] as Number).toInt()).isEqualTo(4)
        assertThat(row["aspect_ratings"].toString()).contains("\"WORK\"", "\"PAY\"")
        assertThat(row["fit_reasons"].toString()).contains("MOSTLY_OPERATION")
        assertThat(row["apply_intent"]).isEqualTo("CONSIDER")
        assertThat(row["save_type"]).isEqualTo("UNSAVED")
        assertThat(listedCount()).isZero()
        assertThat(query.exists(memberId, jobId)).isFalse()
        assertThat(kinds()).containsExactly("RATED")
    }

    @Test
    @DisplayName("저장을 하거나 풀어도 평점이 남고, 평점을 지워도 저장은 남는다")
    fun keepsRatingAndSaveApart() {
        rate(JobRating(total = 5))
        saves.changeSaveType(memberId, jobId, MemberJobSummarySaveType.UNSAVED)
        saves.save(CreateMemberJobSummaryCommand(memberId, jobId, "", "", "", ""))
        flush()
        assertThat((row()["fit_rating"] as Number).toInt()).isEqualTo(5)
        assertThat(listedCount()).isEqualTo(1)

        ratings.clear(memberId, jobId)
        ratings.clear(memberId, jobId)
        flush()

        assertThat(row()["fit_rating"]).isNull()
        assertThat(row()["rated_at"]).isNull()
        assertThat(row()["save_type"]).isEqualTo("SAVED")
        assertThat(kinds()).containsExactly("RATED", "RATING_CLEARED")
    }

    @Test
    @DisplayName("같은 평점을 다시 보내면 이력을 더하지 않고, 바꾸면 이전 평점이 이력에 남는다")
    fun appendsHistoryOnlyOnChange() {
        rate(JobRating(total = 2))
        rate(JobRating(total = 2))
        rate(JobRating(total = 5))

        val totals =
            jdbc.queryForList("SELECT (context #>> '{rating,total}')::int FROM member_job_event ORDER BY id", Int::class.java)
        assertThat(totals).containsExactly(2, 5)
        assertThat(idOf("SELECT count(*) FROM member_job_summary")).isEqualTo(1)
    }

    @Test
    @DisplayName("매긴 평점을 공고 번호로 읽고, 매기지 않은 저장 공고의 평점은 비어 있다")
    fun readsRatings() {
        saves.save(CreateMemberJobSummaryCommand(memberId, jobId, "", "", "", ""))
        flush()
        assertThat(query.findSavedStatesByJobSummaryIds(memberId, setOf(jobId)).getValue(jobId).rating).isNull()
        assertThat(query.findRatedTotals(memberId)).isEmpty()

        val rating =
            JobRating(
                total = 4,
                aspects = mapOf(RatingAspect.TECH to 5),
                reasons =
                    mapOf(RatingAspect.TECH to listOf(RatingReason.KNOWN_TECH)),
            )
        rate(rating)

        val stored = query.findSavedStatesByJobSummaryIds(memberId, setOf(jobId)).getValue(jobId).rating!!
        assertThat(stored.hasSameContent(rating)).isTrue()
        assertThat(query.findRatedTotals(memberId)).isEqualTo(mapOf(jobId to 4))
        assertThat(query.findRatedTotals(insertMember("b"))).isEmpty()
    }

    @Test
    @DisplayName("없는 공고에는 평점을 매길 수 없다")
    fun rejectsUnknownPosting() {
        assertThatThrownBy { ratings.rate(memberId, 999_999, JobRating(total = 3)) }.isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    @DisplayName("이어서 평가할 공고는 모집 중이고 매기지 않은 것만, 직무와 연차를 번갈아 준다")
    fun picksQueue() {
        jdbc.update("UPDATE job_summary SET min_years = 1, closed_date = NULL, posting_status = 'OPEN'")
        val sameGroup = copyPosting("min_years = 3")
        val otherYears = copyPosting("min_years = 7")
        val otherPosition = copyPosting("position_id = 999")
        copyPosting("posting_status = 'CLOSED', closed_at = now()")
        copyPosting("closed_date = current_date - 1")
        copyPosting("is_active = false")

        val all = queue.findUnrated(memberId, 40)
        assertThat(all).containsExactlyInAnyOrder(jobId, sameGroup, otherYears, otherPosition)
        // 같은 묶음의 둘 중 하나는 다른 묶음이 모두 나온 뒤에 나옴
        assertThat(all.last()).isIn(jobId, sameGroup)
        assertThat(queue.findUnrated(memberId, 2)).hasSize(2)

        rate(JobRating(total = 3, source = RatingSource.FIRST_ROUND))
        assertThat(queue.findUnrated(memberId, 40)).containsExactlyInAnyOrder(sameGroup, otherYears, otherPosition)
        assertThat(queue.countFirstRound(memberId)).isEqualTo(1)
        assertThat(queue.countFirstRound(insertMember("b"))).isZero()
    }

    @Test
    @DisplayName("이어서 평가할 공고의 순서는 열 때마다 새로 섞는다")
    fun shufflesQueueEveryTime() {
        jdbc.update("UPDATE job_summary SET min_years = 1, closed_date = NULL, posting_status = 'OPEN'")
        copyPosting("min_years = 3")
        copyPosting("min_years = 7")

        // 두 묶음의 첫 차례 둘과 둘째 차례 하나. 30번 모두 같은 순서일 확률은 거의 없음
        val orders = List(30) { queue.findUnrated(memberId, 40) }.toSet()

        assertThat(orders.size).isGreaterThan(1)
    }

    private fun copyPosting(change: String): Long {
        val columns =
            jdbc
                .queryForList(
                    "SELECT column_name FROM information_schema.columns WHERE table_name = 'job_summary'" +
                        " AND column_name NOT IN ('id', 'job_snapshot_id')",
                    String::class.java,
                ).joinToString()
        val id =
            idOf(
                "INSERT INTO job_summary (job_snapshot_id, $columns)" +
                    " SELECT (SELECT max(job_snapshot_id) + 1 FROM job_summary), $columns FROM job_summary WHERE id = ? RETURNING id",
                jobId,
            )
        jdbc.update("UPDATE job_summary SET $change WHERE id = ?", id)
        return id
    }

    /** 시험 공고를 낸 회사. 원티드 정보까지 모은 상태 */
    private fun collectCompanyOfPosting(): Long {
        val companyId =
            idOf("INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', '1', '예시회사') RETURNING id")
        jdbc.update(
            "INSERT INTO company_source_data (company_profile_id, source, status, payload, fetched_at)" +
                " VALUES (?, 'WANTED', 'FETCHED', '{}'::jsonb, now())",
            companyId,
        )
        return companyId
    }

    private fun levels(member: Long): List<String> =
        jdbc.queryForList("SELECT level FROM member_company_interest WHERE member_id = ?", String::class.java, member)

    private fun save(
        level: CompanyInterestLevel,
        posting: Long = jobId,
        member: Long = memberId,
    ) {
        levelSaves.save(member, posting, level)
        flush()
    }

    @Test
    @DisplayName("국민연금으로만 등록된 회사에도 관심 단계를 남긴다")
    fun keepsLevelOfPensionCompany() {
        val companyId = idOf("INSERT INTO company_profile (platform, external_id, name) VALUES ('NPS', 'x', 'y') RETURNING id")

        assertThat(interests.upsert(memberId, companyId, CompanyInterestLevel.TOP)).isTrue()
    }

    @Test
    @DisplayName("단계를 골라 저장하면 공고 저장과 회사 단계가 함께 남고, 다시 고르면 단계만 바뀐다")
    fun savesWithLevel() {
        val companyId = collectCompanyOfPosting()
        save(CompanyInterestLevel.WATCHING)
        save(CompanyInterestLevel.TOP)
        save(CompanyInterestLevel.INTERESTED, member = insertMember("b"))

        assertThat(row()["save_type"]).isEqualTo("SAVED")
        assertThat(levels(memberId)).containsExactly("TOP")
        val listed = reads.getMySummaries(memberId, null, null, null, null, 0, 20).items.single()
        assertThat(listed.companyProfileId).isEqualTo(companyId)
        assertThat(listed.interestLevel).isEqualTo(CompanyInterestLevel.TOP)
    }

    @Test
    @DisplayName("지원한 공고의 단계를 바꿔도 지원 상태가 남는다")
    fun keepsApplyStateOnLevelChange() {
        collectCompanyOfPosting()
        save(CompanyInterestLevel.WATCHING)
        saves.changeSaveType(memberId, jobId, MemberJobSummarySaveType.APPLY)
        flush()

        save(CompanyInterestLevel.TOP)

        assertThat(row()["save_type"]).isEqualTo("APPLY")
        assertThat(levels(memberId)).containsExactly("TOP")
    }

    @Test
    @DisplayName("저장을 풀면 회사 단계도 지워지고, 같은 회사의 다른 공고를 저장해 두었으면 남는다")
    fun clearsLevelWithLastSavedPosting() {
        collectCompanyOfPosting()
        val other = copyPosting("min_years = 3")
        save(CompanyInterestLevel.TOP)
        save(CompanyInterestLevel.INTERESTED, posting = other)

        assertThat(levelSaves.unsave(memberId, jobId)).isEqualTo(CompanyInterestLevel.INTERESTED)
        flush()
        assertThat(levels(memberId)).containsExactly("INTERESTED")

        assertThat(levelSaves.unsave(memberId, other)).isNull()
        assertThat(levelSaves.unsave(memberId, other)).isNull()
        flush()
        assertThat(levels(memberId)).isEmpty()
        assertThat(listedCount()).isZero()
    }

    @Test
    @DisplayName("제외하면 저장 목록과 평가할 공고에서 빠지고, 풀 때까지 제외로 남는다")
    fun excludesCompany() {
        collectCompanyOfPosting()
        jdbc.update("UPDATE job_summary SET closed_date = NULL, posting_status = 'OPEN'")
        val other = copyPosting("min_years = 3")
        save(CompanyInterestLevel.TOP)
        save(CompanyInterestLevel.TOP, posting = other)

        save(CompanyInterestLevel.EXCLUDED)

        assertThat(row(jobId)["save_type"]).isEqualTo("UNSAVED")
        assertThat(row(other)["save_type"]).isEqualTo("SAVED")
        assertThat(queue.findUnrated(memberId, 40)).isEmpty()
        assertThat(queue.findUnrated(insertMember("b"), 40)).containsExactlyInAnyOrder(jobId, other)
        assertThat(levelSaves.unsave(memberId, other)).isEqualTo(CompanyInterestLevel.EXCLUDED)
        assertThat(levels(memberId)).containsExactly("EXCLUDED")

        levelSaves.clearLevel(memberId, jobId)
        levelSaves.clearLevel(memberId, jobId)

        assertThat(levels(memberId)).isEmpty()
        assertThat(queue.findUnrated(memberId, 40)).containsExactlyInAnyOrder(jobId, other)
    }

    @Test
    @DisplayName("지원한 공고는 회사를 제외해도 지원 상태가 남는다")
    fun keepsApplyStateOnExclude() {
        collectCompanyOfPosting()
        save(CompanyInterestLevel.TOP)
        saves.changeSaveType(memberId, jobId, MemberJobSummarySaveType.APPLY)
        flush()

        save(CompanyInterestLevel.EXCLUDED)

        assertThat(row()["save_type"]).isEqualTo("APPLY")
        assertThat(levels(memberId)).containsExactly("EXCLUDED")
    }

    @Test
    @DisplayName("회사를 모르는 공고와 없는 공고는 단계를 골라 저장할 수 없다")
    fun rejectsLevelWithoutCompany() {
        assertThatThrownBy { levelSaves.save(memberId, jobId, CompanyInterestLevel.TOP) }
            .isInstanceOf(EntityNotFoundException::class.java)
        assertThatThrownBy { levelSaves.save(memberId, 999_999, CompanyInterestLevel.TOP) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    @DisplayName("내 기준은 적은 값 전체로 바뀌고, 적지 않았으면 비어 있다")
    fun savesPreference() {
        assertThat(preferences.get(memberId)).isEqualTo(JobPreference())
        val saved =
            JobPreference(
                skills = listOf("Kotlin", "Kafka"),
                wantedDomains = setOf(CompanyDomain.FINTECH),
                avoidedDomains = setOf(CompanyDomain.GAME),
                baseSalary = 50_000_000,
                currentTechPractices = setOf(TechPractice.CI_CD, TechPractice.MSA),
            )
        preferences.save(memberId, saved.copy(skills = listOf(" Kotlin ", "kotlin", "Kafka")))
        assertThat(preferences.get(memberId)).isEqualTo(saved)

        preferences.save(memberId, JobPreference(skills = listOf("Java")))
        assertThat(preferences.get(memberId)).isEqualTo(JobPreference(skills = listOf("Java")))
    }

    @Test
    @DisplayName("규모, 이름값, 역할, 근무 방식을 매기고, 화면에서 뺀 옛 항목의 별점도 그대로 남는다")
    fun ratesNewAspects() {
        val rating =
            JobRating(
                total = 4,
                aspects =
                    mapOf(
                        RatingAspect.SCALE to 5,
                        RatingAspect.FAME to 3,
                        RatingAspect.ROLE to 4,
                        RatingAspect.WORK_STYLE to 1,
                        RatingAspect.INTERVIEW to 2,
                    ),
                reasons = mapOf(RatingAspect.SCALE to listOf(RatingReason.BIG_TRAFFIC)),
            )
        rate(rating)

        val stored = query.findSavedStatesByJobSummaryIds(memberId, setOf(jobId)).getValue(jobId).rating!!
        assertThat(stored.hasSameContent(rating)).isTrue()
    }

    @Test
    @DisplayName("기술 후보는 내가 저장하거나 지원한 공고에서, 여러 공고에 나온 것부터 준다")
    fun findsSkillCandidates() {
        jdbc.update("UPDATE job_summary SET tech_stack = 'Kotlin, Kafka'")
        val applied = copyPosting("tech_stack = 'Kafka,Redis,'")
        copyPosting("tech_stack = 'COBOL'")
        val rated = copyPosting("tech_stack = 'Fortran'")
        saves.save(CreateMemberJobSummaryCommand(memberId, jobId, "", "", "", ""))
        saves.save(CreateMemberJobSummaryCommand(memberId, applied, "", "", "", ""))
        saves.changeSaveType(memberId, applied, MemberJobSummarySaveType.APPLY)
        ratings.rate(memberId, rated, JobRating(total = 1))
        flush()

        assertThat(preferences.findSkillCandidates(memberId)).containsExactly("Kafka", "Kotlin", "Redis")
        assertThat(preferences.findSkillCandidates(insertMember("b"))).isEmpty()
    }

    @Test
    @DisplayName("저장 목록에 공고의 마감과 등록 시각을 함께 준다")
    fun listsDeadline() {
        jdbc.update("UPDATE job_summary SET posting_status = 'OPEN', closed_date = current_date - 1, created_at = '2026-01-02 03:04:05'")
        val open = copyPosting("closed_date = NULL")
        saves.save(CreateMemberJobSummaryCommand(memberId, jobId, "", "", "", ""))
        saves.save(CreateMemberJobSummaryCommand(memberId, open, "", "", "", ""))
        flush()

        val items = query.findMySummaries(memberId, null, null, null, null, 0, 20).items.associateBy { it.jobSummaryId }
        assertThat(items.getValue(jobId).closed).isTrue()
        assertThat(items.getValue(jobId).closedDate).isEqualTo(LocalDate.now().minusDays(1))
        assertThat(items.getValue(jobId).postedAt).isEqualTo(LocalDateTime.of(2026, 1, 2, 3, 4, 5))
        assertThat(items.getValue(open).closed).isFalse()
        assertThat(items.getValue(open).closedDate).isNull()
    }

    @Test
    @DisplayName("보인 기록은 하루 한 번만 남고, 없는 공고는 건너뛴다")
    fun recordsEvents() {
        val shown = JobEvent(jobId, JobEventKind.SHOWN)
        val opened = JobEvent(jobId, JobEventKind.OPENED)
        events.appendAll(memberId, listOf(shown, shown, JobEvent(999_999, JobEventKind.SHOWN)))
        events.appendAll(memberId, listOf(shown, opened, opened.copy(context = JobEventContext(screen = JobScreen.RATING))))

        assertThat(kinds()).containsExactly("SHOWN", "OPENED", "OPENED")
        assertThat(jdbc.queryForList("SELECT context ->> 'screen' FROM member_job_event ORDER BY id", String::class.java))
            .containsExactly(null, null, "RATING")
        assertThatThrownBy { events.appendAll(memberId, listOf(JobEvent(jobId, JobEventKind.RATED))) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { events.appendAll(memberId, List(101) { shown }) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
