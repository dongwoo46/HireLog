package com.hirelog.api.company.application

// 주소를 열지 않고 번호만 꺼냄. 앞에 다른 주소가 붙은 값은 받지 않음
private val WANTED_COMPANY = Regex("(?:(?:https?://)?(?:www\\.)?wanted\\.co\\.kr/company/)?([1-9]\\d{0,17})/?(?:[?#].*)?")

fun wantedCompanyNumber(address: String): String =
    requireNotNull(WANTED_COMPANY.matchEntire(address.trim())) { "원티드 회사 주소(wanted.co.kr/company/번호)를 붙여 주세요." }
        .groupValues[1]
