package com.hirelog.api.job.domain.type

/** 직무를 크게 나눈 값. 이름은 position_category 의 name 과 같음 */
enum class JobGroup(
    val categoryNames: List<String>,
) {
    DEVELOPMENT(
        listOf("IT / Software", "Data / AI", "Infrastructure / Platform", "Security / Quality", "IT Planning / Support"),
    ),
    PLANNING(listOf("Product / Planning")),
}
