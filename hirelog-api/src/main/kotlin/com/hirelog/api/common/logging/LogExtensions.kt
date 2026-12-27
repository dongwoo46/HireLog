package com.hirelog.api.common.logging

import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.sql.SQLException

val Any.log: Logger
    get() = LoggerFactory.getLogger(this::class.java)

private const val MAX_CAUSES = 5
private const val OWN_PACKAGE = "com.hirelog"

/** 원인까지 종류, SQLSTATE, 우리 코드의 자리만 이음. 메시지에는 저장하려던 값이나 접속 정보가 실릴 수 있음 */
fun Throwable.describeWithoutMessage(): String =
    generateSequence(this) { it.cause }.take(MAX_CAUSES).joinToString(" <- ") { error ->
        val state = (error as? SQLException)?.sqlState?.let { "($it)" }.orEmpty()
        val place = error.stackTrace.run { firstOrNull { it.className.startsWith(OWN_PACKAGE) } ?: firstOrNull() }
        "${error.javaClass.simpleName}$state at $place"
    }
