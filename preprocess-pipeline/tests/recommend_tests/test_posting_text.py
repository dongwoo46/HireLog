# tests/recommend_tests/test_posting_text.py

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

    def test_직급은_제목에서만_읽는다(self):
        self.assertTrue(read_facts("시니어 백엔드 개발자", "").is_senior)
        self.assertTrue(read_facts("Backend Lead", "").is_senior)
        self.assertFalse(read_facts("백엔드 개발자", "시니어와 함께").is_senior)
        self.assertFalse(read_facts("리드타임 단축 기획자", "").is_senior)
        self.assertFalse(read_facts("Leading Tech 개발자", "").is_senior)

    def test_보상과_개발_문화를_찾는다(self):
        facts = read_facts("", "성과급, 스톡옵션. 코드 리뷰와 단위 테스트를 합니다")

        self.assertTrue(facts.has_bonus and facts.has_stock)
        self.assertEqual(facts.culture, ("codeReview", "testing"))


if __name__ == "__main__":
    unittest.main()
