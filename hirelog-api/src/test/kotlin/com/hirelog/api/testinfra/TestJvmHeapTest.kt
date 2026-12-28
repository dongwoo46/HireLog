package com.hirelog.api.testinfra

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("시험 JVM 설정 테스트")
class TestJvmHeapTest {
    /** 기본 512MB 로 Deploy Release 의 시험이 OOM (2026-12-28, run 52151640741) */
    @Test
    @DisplayName("시험 JVM 의 최대 힙이 1GB 를 넘는다")
    fun hasEnoughHeap() {
        assertThat(Runtime.getRuntime().maxMemory()).isGreaterThan(1L shl 30)
    }
}
