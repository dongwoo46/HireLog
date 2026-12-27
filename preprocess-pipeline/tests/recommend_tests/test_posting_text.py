# tests/recommend_tests/test_posting_text.py

import time
import unittest

from recommend.posting_text import read_facts, read_users


class PostingTextTest(unittest.TestCase):
    def test_사람_수가_붙은_숫자만_이용자_수로_읽는다(self):
        cases = {
            "월 300만 명이 쓰는 서비스": 3_000_000,
            "MAU 1,200만의 플랫폼": 12_000_000,
            "누적 다운로드 1.5천만 돌파": 15_000_000,
            "가입자 1억, 사용자 200만": 100_000_000,
            "50만+ 사용자가 믿고 씁니다": 500_000,
            "거래액 300억을 돌파": None,
            "연봉 6,000만 원": None,
            "회원사 30곳": None,
            "사용자 1억 5천만 명": 150_000_000,
            "월 사용자 3,000,000명": 3_000_000,
            "직원수 44만명": None,
            "임직원 1만 명과 함께": None,
            "회원 30만원 상당의 키트": None,
            "유저에게 총 3억 원 지급": None,
            "회원 1억 5천만 원 상당": None,
            "유저에게 3만 5천원 쿠폰": None,
            f"사용자 {'9' * 400}만": None,
            "": None,
        }
        for text, expected in cases.items():
            with self.subTest(text=text):
                self.assertEqual(read_users(text), expected)

    def test_근무_방식을_부정하는_말은_적힌_것으로_보지_않는다(self):
        self.assertTrue(read_facts("", "주 2회 재택근무").is_remote)
        self.assertTrue(read_facts("", "시차 출퇴근").is_flexible)
        self.assertFalse(read_facts("", "재택근무 불가").is_remote)
        self.assertFalse(read_facts("", "본사로 출근").is_remote)
        self.assertFalse(read_facts("", "재택근무를 지원하지 않습니다").is_remote)
        self.assertFalse(read_facts("", "유연근무 불가").is_flexible)
        self.assertTrue(read_facts("", "재택 제한 없음").is_remote)
        self.assertTrue(read_facts("", "재택근무를 눈치 볼 필요 없이").is_remote)
        only_flexible = read_facts("", "유연근무 (재택근무 없음)")
        self.assertTrue(only_flexible.is_flexible)
        self.assertFalse(only_flexible.is_remote)
        self.assertTrue(read_facts("", "재택근무 가능, 야근 없음").is_remote)

    def test_직급은_제목에서만_읽는다(self):
        self.assertTrue(read_facts("시니어 백엔드 개발자", "").is_senior)
        self.assertTrue(read_facts("Backend Lead", "").is_senior)
        self.assertFalse(read_facts("백엔드 개발자", "시니어와 함께").is_senior)
        self.assertFalse(read_facts("리드타임 단축 기획자", "").is_senior)
        self.assertFalse(read_facts("Leading Tech 개발자", "").is_senior)
        self.assertTrue(read_facts("테크리드", "").is_senior)
        self.assertTrue(read_facts("Lead Generative AI Engineer", "").is_senior)
        self.assertFalse(read_facts("하이브리드 앱 개발자", "").is_senior)
        self.assertFalse(read_facts("스마트그리드 백엔드 개발자", "").is_senior)

    def test_회사가_받은_상과_1위만_이름값으로_읽는다(self):
        awarded = (
            "CES 2026 혁신상 수상",
            "모바일 어워드 코리아 4년 연속",
            "창업경진대회 대상 (2014)",
            "데모데이 최우수상",
            "업계 1위 서비스",
            "국내 1위 서비스를 함께 만들어갈 분",
            "[수상경력]",
            "국내 최초 유니콘 기업에 등극",
            "중기부 아기유니콘 선정",
        )
        for text in awarded:
            with self.subTest(text=text):
                self.assertTrue(read_facts("", text).has_award)
        others = (
            "데이터 분석 경진대회 수상 경험이 있으신 분",
            "공모전 수상자 우대",
            "공모전 수상 경력 우대",
            "특수상황 대응",
            "수상한 거래 탐지",
            "우수상품 기획",
            "분기별 우수 동료상 수상",
            "글로벌 고객 대상 서비스 경험",
            "모집 대상",
            "업계 1위를 향해 달립니다",
            "국내 1위 플랫폼을 목표로",
            "글로벌 유니콘을 향한 도약",
            "유니콘 기업 CEO 대상 간담회",
        )
        for text in others:
            with self.subTest(text=text):
                self.assertFalse(read_facts("", text).has_award)

    def test_아주_긴_줄도_바로_읽는다(self):
        started = time.perf_counter()
        for text in ("1" * 50_000, "1만" + " " * 50_000, "1위" + " " * 50_000):
            read_facts("", text)
        self.assertLess(time.perf_counter() - started, 2)

    def test_보상과_개발_문화를_찾는다(self):
        facts = read_facts("", "성과급, 스톡옵션. 코드 리뷰와 단위 테스트를 합니다")

        self.assertTrue(facts.has_bonus and facts.has_stock)
        self.assertEqual(facts.culture, ("codeReview", "testing"))


if __name__ == "__main__":
    unittest.main()
