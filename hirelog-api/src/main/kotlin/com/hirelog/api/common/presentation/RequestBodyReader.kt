package com.hirelog.api.common.presentation

import jakarta.servlet.http.HttpServletRequest
import java.io.IOException

/** 본문을 객체로 받으면 크기를 재기 전에 메모리에 모두 올라가 직접 읽음. 상한보다 1바이트까지 더 읽음 */
fun HttpServletRequest.readBodyUpTo(maxBytes: Int): ByteArray =
    try {
        inputStream.readNBytes(maxBytes + 1)
    } catch (e: IOException) {
        // 올리다 창을 닫은 요청. 서버 오류가 아님
        throw IllegalArgumentException("파일을 끝까지 받지 못했어요. 다시 올려 주세요.", e)
    }
