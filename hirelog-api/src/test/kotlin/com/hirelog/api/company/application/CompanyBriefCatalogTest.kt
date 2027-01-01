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
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@DisplayName("회사 전체 값 보관 테스트")
class CompanyBriefCatalogTest {
    private val companyQuery = mockk<CompanyInfoQuery>()
    private val briefReader = mockk<CompanyBriefReader>()
    private var now = 0L
    private val catalog = CompanyBriefCatalog(companyQuery, briefReader) { now }
    private val view = CompanyBriefView(1, "회사 1", null, null, emptyList(), null, null)

    @BeforeEach
    fun setUp() {
        every { companyQuery.findAll() } returns listOf(CompanyRecord(1, "회사 1", emptyList(), "WANTED"))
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

        every { companyQuery.findAll() } returns listOf(CompanyRecord(1, "회사 1", emptyList(), "WANTED"))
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
        val results = readTogether { listOf(CompanyRecord(1, "회사 1", emptyList(), "WANTED")) }

        results.forEach { assertThat(it.getOrThrow()).containsExactly(view) }
        verify(exactly = 1) { companyQuery.findAll() }
    }

    @Test
    @DisplayName("기다리던 호출은 앞 읽기의 실패를 함께 받고 다시 읽지 않는다")
    fun sharesFailureWithWaitingCalls() {
        val results = readTogether { throw IllegalStateException("db") }

        results.forEach { assertThat(it.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java) }
        verify(exactly = 1) { companyQuery.findAll() }
    }

    /** 첫 호출이 읽는 동안 나머지가 모두 기다리게 한 뒤 읽기를 끝냄 */
    private fun readTogether(load: () -> List<CompanyRecord>): List<Result<List<CompanyBriefView>>> {
        val release = CountDownLatch(1)
        every { companyQuery.findAll() } answers {
            release.await(WAIT_SECONDS, TimeUnit.SECONDS)
            load()
        }
        val results = ConcurrentLinkedQueue<Result<List<CompanyBriefView>>>()
        val threads = List(CALLERS) { thread { results.add(runCatching { catalog.read() }) } }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS)
        while (threads.count { it.state == Thread.State.WAITING } < CALLERS - 1 && System.nanoTime() < deadline) {
            Thread.sleep(1)
        }
        assertThat(threads.count { it.state == Thread.State.WAITING }).isEqualTo(CALLERS - 1)
        release.countDown()
        threads.forEach { it.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS)) }
        assertThat(results).hasSize(CALLERS)
        return results.toList()
    }

    private companion object {
        const val CALLERS = 4
        const val WAIT_SECONDS = 5L
    }
}
