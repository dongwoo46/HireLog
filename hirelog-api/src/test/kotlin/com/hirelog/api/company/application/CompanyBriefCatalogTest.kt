package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyBriefView
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("회사 전체 값 보관 테스트")
class CompanyBriefCatalogTest {
    private val companyQuery = mockk<CompanyInfoQuery>()
    private val briefReader = mockk<CompanyBriefReader>()
    private var now = 0L
    private val catalog = CompanyBriefCatalog(companyQuery, briefReader) { now }
    private val view = CompanyBriefView(1, "회사 1", null, null, emptyList(), null, null)

    @BeforeEach
    fun setUp() {
        every { companyQuery.findAll() } returns listOf(CompanyRecord(1, "회사 1", emptyList()))
        every { briefReader.read(any()) } returns view
    }

    private fun pass(duration: Duration) {
        now += duration.toNanos()
    }

    @Test
    @DisplayName("10분 안에는 다시 읽지 않는다")
    fun keepsForTenMinutes() {
        assertThat(catalog.read()).containsExactly(view)
        pass(Duration.ofMinutes(10).minusNanos(1))
        assertThat(catalog.read()).containsExactly(view)

        verify(exactly = 1) { companyQuery.findAll() }
        verify(exactly = 1) { briefReader.read(any()) }
    }

    @Test
    @DisplayName("10분이 지나면 바뀐 값을 읽는다")
    fun reloadsAfterTenMinutes() {
        catalog.read()
        every { companyQuery.findAll() } returns emptyList()
        pass(Duration.ofMinutes(10))

        assertThat(catalog.read()).isEmpty()
    }

    @Test
    @DisplayName("회사가 하나도 없는 결과는 보관하지 않는다")
    fun doesNotKeepEmptyResult() {
        every { companyQuery.findAll() } returns emptyList()
        assertThat(catalog.read()).isEmpty()

        every { companyQuery.findAll() } returns listOf(CompanyRecord(1, "회사 1", emptyList()))
        assertThat(catalog.read()).containsExactly(view)
    }

    @Test
    @DisplayName("읽기에 실패하면 지난 값을 내지 않고, 다음 호출이 다시 읽는다")
    fun doesNotKeepFailure() {
        catalog.read()
        every { companyQuery.findAll() } throws IllegalStateException("db")
        pass(Duration.ofMinutes(10))
        assertThatThrownBy { catalog.read() }.isInstanceOf(IllegalStateException::class.java)

        every { companyQuery.findAll() } returns emptyList()
        assertThat(catalog.read()).isEmpty()
    }

    @Test
    @DisplayName("동시에 처음 읽어도 한 번만 읽는다")
    fun loadsOnceForConcurrentCalls() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        every { companyQuery.findAll() } answers {
            started.countDown()
            release.await(5, TimeUnit.SECONDS)
            listOf(CompanyRecord(1, "회사 1", emptyList()))
        }
        val executor = Executors.newFixedThreadPool(4)
        try {
            val results = List(4) { executor.submit<List<CompanyBriefView>> { catalog.read() } }
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue()
            release.countDown()

            results.forEach { assertThat(it.get(5, TimeUnit.SECONDS)).containsExactly(view) }
            verify(exactly = 1) { companyQuery.findAll() }
        } finally {
            executor.shutdownNow()
        }
    }
}
