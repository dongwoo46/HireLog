package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.PensionWorkplaceClient
import com.hirelog.api.company.application.port.PensionWorkplaceRow
import io.github.resilience4j.ratelimiter.RateLimiter
import io.github.resilience4j.ratelimiter.RateLimiterConfig
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.YearMonth
import java.time.format.DateTimeFormatter

data class PensionWorkplaceView(
    val name: String,
    val businessNo: String,
    val address: String,
)

data class PensionWorkplaceSearchView(
    val workplaces: List<PensionWorkplaceView>,
    /** 이름이 흔해 읽지 않음 */
    val tooMany: Boolean,
)

/** 우리 회사로 고를 사업장 검색. 가입 중인 곳을 고르는 기준은 수집기(nps_lookup.py)와 같음 */
@Service
class PensionWorkplaceSearchService(
    private val client: PensionWorkplaceClient,
) {
    companion object {
        private const val MIN_NAME_LENGTH = 2
        private const val MAX_NAME_LENGTH = 100
        private const val BUSINESS_NO_LENGTH = 6
        private const val MAX_SILENT_MONTHS = 3L
        private const val CALLS_PER_MINUTE = 20
        private val MONTH_KEY = DateTimeFormatter.ofPattern("yyyyMM")
    }

    // 하루 한도 10,000번을 수집기와 함께 씀. 인스턴스마다 따로 셈
    private val limiter =
        RateLimiter.of(
            "pensionWorkplaceSearch",
            RateLimiterConfig
                .custom()
                .limitForPeriod(CALLS_PER_MINUTE)
                .limitRefreshPeriod(Duration.ofMinutes(1))
                .timeoutDuration(Duration.ZERO)
                .build(),
        )

    fun search(name: String): PensionWorkplaceSearchView {
        val query = name.trim()
        require(query.length in MIN_NAME_LENGTH..MAX_NAME_LENGTH) {
            "회사 이름은 ${MIN_NAME_LENGTH}자부터 ${MAX_NAME_LENGTH}자까지 적어 주세요."
        }
        RateLimiter.waitForPermission(limiter)
        val rows = client.find(query) ?: return PensionWorkplaceSearchView(emptyList(), tooMany = true)
        return PensionWorkplaceSearchView(workplacesOf(rows), tooMany = false)
    }

    private fun workplacesOf(rows: List<PensionWorkplaceRow>): List<PensionWorkplaceView> {
        val oldest = YearMonth.now().minusMonths(MAX_SILENT_MONTHS).format(MONTH_KEY)
        return rows
            .filter { it.businessNo.length == BUSINESS_NO_LENGTH && it.name.isNotBlank() }
            .groupBy { it.businessNo to it.name }
            .values
            .flatMap { current(it, oldest) }
            .sortedWith(compareBy({ it.name }, { it.address }))
    }

    /** 가장 최근 달의 주소. 그 뒤에 탈퇴했거나 오래 안 보이면 없음 */
    private fun current(
        rows: List<PensionWorkplaceRow>,
        oldest: String,
    ): List<PensionWorkplaceView> {
        val (joined, withdrawn) = rows.partition { it.joined }
        val latest =
            joined
                .maxOfOrNull { it.month }
                ?.takeIf { month -> month >= oldest && withdrawn.none { it.month > month } }
                ?: return emptyList()
        return joined
            .filter { it.month == latest }
            .map { PensionWorkplaceView(it.name, it.businessNo, it.address) }
            .distinct()
    }
}
