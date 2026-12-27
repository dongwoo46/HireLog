package com.hirelog.api.recommend.application.compute

import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.recommend.application.compute.port.RecommendRequestStore
import com.hirelog.api.recommend.application.feature.RecommendFeatureScheduler
import com.hirelog.api.recommend.application.profile.CareerProfileStatusView
import com.hirelog.api.recommend.application.profile.port.CareerProfileStore
import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.LocalDateTime

@DisplayName("지금 계산 테스트")
class RecommendComputeServiceTest {
    private val profiles = mockk<CareerProfileStore>()
    private val requests = mockk<RecommendRequestStore>()
    private val rankings = mockk<RecommendationStore>()
    private val writeService = mockk<RecommendRequestWriteService>(relaxed = true)
    private val features = mockk<RecommendFeatureScheduler>(relaxed = true)
    private val service = RecommendComputeService(profiles, requests, rankings, writeService, features)
    private val at = LocalDateTime.of(2026, 12, 28, 1, 0)

    private fun request(
        status: RecommendRequestStatus,
        rankedBefore: LocalDateTime? = at,
    ) = RecommendRequest(7, status, at, null, rankedBefore, isDelayed = false)

    @BeforeEach
    fun setUp() {
        every { profiles.findStatus(7) } returns CareerProfileStatusView(at.toLocalDate(), at)
        every { rankings.findLatestTime(7) } returns at
        every { requests.find(7) } returns null
        every { requests.findProgress(7) } returns ComputeProgress(400, 1000)
    }

    @Test
    @DisplayName("재료를 새로 만든 다음 요청을 남긴다")
    fun refreshesBeforeRequest() {
        service.request(7)

        verifyOrder {
            features.refresh()
            writeService.add(7)
        }
    }

    @Test
    @DisplayName("커리어 파일이 없으면 요청을 남기지 않는다")
    fun requiresProfile() {
        every { profiles.findStatus(7) } returns null

        assertThatThrownBy { service.request(7) }.isInstanceOf(BusinessException::class.java).hasMessageContaining("커리어 파일")
        verify(exactly = 0) { writeService.add(any()) }
        assertThat(service.read(7).hasProfile).isFalse()
    }

    @ParameterizedTest
    @EnumSource(RecommendRequestStatus::class)
    @DisplayName("기다리거나 계산 중이면 다시 시작하지 않고 상태를 준다")
    fun skipsWhileActive(status: RecommendRequestStatus) {
        every { requests.find(7) } returns request(status)

        val view = service.request(7)

        assertThat(view.status).isEqualTo(status)
        verify(exactly = if (status.isActive) 0 else 1) { writeService.add(7) }
        // 전체 공고를 세는 조회라 계산 중에만 부름
        assertThat(view.progress != null).isEqualTo(status == RecommendRequestStatus.RUNNING)
    }

    @Test
    @DisplayName("누른 뒤 점수가 새로 남았을 때만 순위가 바뀐 것으로 본다")
    fun tellsChange() {
        every { requests.find(7) } returns request(RecommendRequestStatus.SUCCEEDED)
        assertThat(service.read(7).isChanged).isFalse()

        verifyOrder {
            requests.find(7)
            rankings.findLatestTime(7)
        }

        every { requests.find(7) } returns request(RecommendRequestStatus.SUCCEEDED, rankedBefore = null)
        assertThat(service.read(7).isChanged).isTrue()
        assertThat(service.read(7).rankedUntil).isEqualTo(at)
    }
}
