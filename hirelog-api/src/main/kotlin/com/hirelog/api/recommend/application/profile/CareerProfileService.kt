package com.hirelog.api.recommend.application.profile

import com.hirelog.api.recommend.application.profile.port.CareerProfileStore
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime

/** 올린 날짜와 동기화 시각만 알려줌. 벡터와 점수는 응답에 싣지 않음 */
data class CareerProfileStatusView(
    val createdOn: LocalDate? = null,
    val uploadedAt: LocalDateTime? = null,
    val lastSyncedAt: LocalDateTime? = null,
)

@Service
class CareerProfileService(
    private val store: CareerProfileStore,
    private val parser: CareerProfileParser,
) {
    @Transactional(readOnly = true)
    fun getStatus(memberId: Long): CareerProfileStatusView = store.findStatus(memberId) ?: CareerProfileStatusView()

    @Transactional
    fun save(
        memberId: Long,
        file: ByteArray,
    ) = store.replace(memberId, parser.parse(file))
}
