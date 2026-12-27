package com.hirelog.api.job.application.crawl

import com.hirelog.api.job.application.summary.pipeline.RuleBasedJobSummarizer
import com.hirelog.api.job.domain.model.CrawlCandidate
import com.hirelog.api.job.domain.model.PostingContent
import com.hirelog.api.job.domain.type.RecruitmentPeriodType
import org.springframework.stereotype.Component
import java.time.LocalDate

/** 수집 원본을 공고 본문으로 옮김. 처음 저장할 때와 같은 변환을 씀 */
@Component
class PostingContentReader(
    private val postingMapper: WantedPostingMapper,
    private val summarizer: RuleBasedJobSummarizer,
) {
    /** @param knownClosedDate 새 마감일을 해석하지 못할 때 지키는 값. 지우면 상시채용으로 보임 */
    fun read(
        candidate: CrawlCandidate,
        knownClosedDate: LocalDate?,
    ): PostingContent {
        val detail = checkNotNull(candidate.detail) { "detail is missing: ${candidate.url}" }
        val posting = postingMapper.map(detail, candidate.url, candidate.brandName, candidate.positionName)
        val result = summarizer.summarize(posting.command)
        val unreadableDate = posting.command.recruitmentPeriodType == RecruitmentPeriodType.UNKNOWN
        return PostingContent(
            summaryText = result.summary,
            responsibilities = result.responsibilities,
            requiredQualifications = result.requiredQualifications,
            preferredQualifications = result.preferredQualifications,
            techStack = result.techStack,
            recruitmentProcess = result.recruitmentProcess,
            benefits = result.benefits,
            additionalInfo = result.additionalInfo,
            careerType = posting.careerType,
            careerYears = posting.careerYears,
            closedDate = if (unreadableDate) knownClosedDate else posting.command.closedDate,
            conditions = posting.conditions,
        )
    }
}
