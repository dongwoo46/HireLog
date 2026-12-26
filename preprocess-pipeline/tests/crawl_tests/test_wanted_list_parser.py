# tests/crawl/test_wanted_list_parser.py
#
# 실행: PYTHONPATH=src python -m unittest discover -s tests -p "test_*.py"

import unittest

from crawl.wanted_list_parser import (
    MAX_BRAND_NAME_LENGTH,
    MAX_POSITION_NAME_LENGTH,
    canonical_job_url,
    is_caught_up,
    parse_wanted_list,
)


class CaughtUpTest(unittest.TestCase):

    KNOWN = {
        "https://www.wanted.co.kr/wd/1",
        "https://www.wanted.co.kr/wd/2",
    }

    def test_href를_저장된_URL_모양으로_바꾼다(self):
        self.assertEqual(
            canonical_job_url("/wd/0123?utm=x"), "https://www.wanted.co.kr/wd/123"
        )
        self.assertIsNone(canonical_job_url("/company/1"))

    def test_새로_불러온_카드가_전부_이미_알던_URL이면_따라잡은_것이다(self):
        self.assertTrue(is_caught_up(["/wd/1", "/wd/2?x=1"], self.KNOWN))

    def test_모르는_URL이_하나라도_있으면_따라잡지_못한_것이다(self):
        self.assertFalse(is_caught_up(["/wd/1", "/wd/3"], self.KNOWN))

    def test_카드가_하나도_없으면_따라잡은_것이_아니다(self):
        self.assertFalse(is_caught_up([], self.KNOWN))
        self.assertFalse(is_caught_up(["/company/1"], self.KNOWN))

    def test_알던_URL이_없으면_따라잡지_못한_것이다(self):
        self.assertFalse(is_caught_up(["/wd/1"], set()))


def _card(job_id, position, company, badge=""):
    badge_html = (
        f'<div class="JobCard_JobCard__thumb__reward__x1"><span>{badge}</span></div>'
        if badge
        else ""
    )
    position_html = (
        f'<span class="JobCard_JobCard__body__position__a1 montage-1">{position}</span>'
        if position is not None
        else ""
    )
    company_html = (
        f'<span class="CompanyNameWithLocationPeriod_CompanyNameWithLocationPeriod__company__b2 montage-2">{company}</span>'
        if company is not None
        else ""
    )
    return (
        f'<a href="/wd/{job_id}">{badge_html}'
        f'<div class="JobCard_JobCard__body__c3">{position_html}{company_html}'
        f'<span class="CompanyNameWithLocationPeriod_CompanyNameWithLocationPeriod__location__d4">서울 · 경력 3년</span>'
        f"</div></a>"
    )


class WantedListParserTest(unittest.TestCase):

    def test_클래스_앞부분이_배포_해시로_바뀌어도_카드를_읽는다(self):
        # 2026-12-26 실측. 접두가 JobCard_ 에서 MKiT4W_ 로 바뀌어 전 카드가 버려짐
        html = (
            '<a href="/wd/405043">'
            '<span class="MKiT4W_JobCard__body__position montage-1prdyft">Data Engineer</span>'
            '<span class="_6IBPeG_CompanyNameWithLocationPeriod__company montage-1err02v">리소리우스</span>'
            "</a>"
        )

        candidates, skipped = parse_wanted_list(html)

        self.assertEqual(skipped, 0)
        self.assertEqual(
            [(c.position_name, c.brand_name) for c in candidates],
            [("Data Engineer", "리소리우스")],
        )

    def test_카드에서_회사와_포지션과_URL을_뽑는다(self):
        html = _card(400069, "서버 개발자", "롯데카드")

        candidates, skipped = parse_wanted_list(html)

        self.assertEqual(skipped, 0)
        self.assertEqual(len(candidates), 1)
        self.assertEqual(candidates[0].url, "https://www.wanted.co.kr/wd/400069")
        self.assertEqual(candidates[0].platform, "WANTED")
        self.assertEqual(candidates[0].brand_name, "롯데카드")
        self.assertEqual(candidates[0].position_name, "서버 개발자")

    def test_합격보상금_배지가_있어도_포지션이_정확하다(self):
        html = _card(1, "백엔드 엔지니어", "지마켓", badge="합격보상금 100만원")

        candidates, _ = parse_wanted_list(html)

        self.assertEqual(candidates[0].position_name, "백엔드 엔지니어")

    def test_같은_공고_ID는_한_번만_담는다(self):
        html = _card(1, "A", "회사") + _card(1, "A", "회사") + _card(2, "B", "회사")

        candidates, skipped = parse_wanted_list(html)

        self.assertEqual([c.url[-1] for c in candidates], ["1", "2"])
        self.assertEqual(skipped, 0)

    def test_회사명이_없으면_채우지_않고_건너뛴다(self):
        html = _card(1, "A", None) + _card(2, "B", "회사")

        candidates, skipped = parse_wanted_list(html)

        self.assertEqual(len(candidates), 1)
        self.assertEqual(skipped, 1)

    def test_컬럼_길이를_넘는_포지션은_건너뛴다(self):
        html = _card(1, "가" * (MAX_POSITION_NAME_LENGTH + 1), "회사")

        candidates, skipped = parse_wanted_list(html)

        self.assertEqual(candidates, [])
        self.assertEqual(skipped, 1)

    def test_공고_링크가_아니면_무시한다(self):
        html = '<a href="/company/1">회사</a><a href="/wd/abc">x</a>' + _card(3, "C", "회사")

        candidates, skipped = parse_wanted_list(html)

        self.assertEqual(len(candidates), 1)
        self.assertEqual(skipped, 0)

    def test_같은_ID의_무효_앵커가_먼저_나와도_정상_카드를_잃지_않는다(self):
        html = '<a href="/wd/7"><img/></a>' + _card(7, "백엔드", "회사")

        candidates, skipped = parse_wanted_list(html)

        self.assertEqual(len(candidates), 1)
        self.assertEqual(candidates[0].url, "https://www.wanted.co.kr/wd/7")

    def test_쿼리_프래그먼트_끝슬래시_절대경로_href도_같은_공고로_정규화한다(self):
        html = (
            _card("7?utm=x", "A", "회사")
            + _card("8#top", "B", "회사")
            + _card("9/", "C", "회사")
        )

        candidates, _ = parse_wanted_list(html)

        self.assertEqual(
            [c.url for c in candidates],
            [
                "https://www.wanted.co.kr/wd/7",
                "https://www.wanted.co.kr/wd/8",
                "https://www.wanted.co.kr/wd/9",
            ],
        )

    def test_절대경로_href도_받는다(self):
        html = (
            '<a href="https://www.wanted.co.kr/wd/5">'
            '<span class="JobCard_JobCard__body__position__a1">P</span>'
            '<span class="CompanyNameWithLocationPeriod_CompanyNameWithLocationPeriod__company__b2">C</span>'
            "</a>"
        )

        candidates, _ = parse_wanted_list(html)

        self.assertEqual(candidates[0].url, "https://www.wanted.co.kr/wd/5")

    def test_선행_0이_있는_ID는_같은_공고로_합친다(self):
        html = _card(123, "A", "회사") + _card("0123", "A", "회사")

        candidates, _ = parse_wanted_list(html)

        self.assertEqual(len(candidates), 1)
        self.assertEqual(candidates[0].url, "https://www.wanted.co.kr/wd/123")

    def test_유니코드_숫자_ID는_무시한다(self):
        html = _card("١٢٣", "A", "회사")

        candidates, _ = parse_wanted_list(html)

        self.assertEqual(candidates, [])

    def test_보이지_않는_문자는_제거하고_공고는_살린다(self):
        # 실제 원티드 공고 402352 의 제목에 제로폭 공백(U+200B)이 들어 있었다
        html = _card(1, "ML Infra ​Engineer", "회사") + _card(2, "백엔드\x00", "회사")

        candidates, skipped = parse_wanted_list(html)

        self.assertEqual(
            [c.position_name for c in candidates], ["ML Infra Engineer", "백엔드"]
        )
        self.assertEqual(skipped, 0)

    def test_보이지_않는_문자만_있는_이름은_건너뛴다(self):
        html = (
            _card(1, "​", "회사")
            + _card(2, "백엔드", "​\x00")
            + _card(3, "정상", "회사")
        )

        candidates, skipped = parse_wanted_list(html)

        self.assertEqual([c.url[-1] for c in candidates], ["3"])
        self.assertEqual(skipped, 2)

    def test_이름_안의_공백과_개행은_한_칸으로_정리한다(self):
        html = _card(1, "백엔드\n  엔지니어", "회사")

        candidates, _ = parse_wanted_list(html)

        self.assertEqual(candidates[0].position_name, "백엔드 엔지니어")

    def test_길이_상한은_하류_컬럼_길이와_같다(self):
        # brand.name VARCHAR(100), command_position_name VARCHAR(255)
        self.assertEqual(MAX_BRAND_NAME_LENGTH, 100)
        self.assertEqual(MAX_POSITION_NAME_LENGTH, 255)

    def test_포지션_255자는_통과하고_256자는_건너뛴다(self):
        ok, _ = parse_wanted_list(_card(1, "가" * MAX_POSITION_NAME_LENGTH, "회사"))
        ng, skipped = parse_wanted_list(
            _card(1, "가" * (MAX_POSITION_NAME_LENGTH + 1), "회사")
        )

        self.assertEqual(len(ok), 1)
        self.assertEqual(ng, [])
        self.assertEqual(skipped, 1)

    def test_회사명_100자는_통과하고_101자는_건너뛴다(self):
        ok, _ = parse_wanted_list(_card(1, "P", "가" * MAX_BRAND_NAME_LENGTH))
        ng, skipped = parse_wanted_list(_card(1, "P", "가" * (MAX_BRAND_NAME_LENGTH + 1)))

        self.assertEqual(len(ok), 1)
        self.assertEqual(ng, [])
        self.assertEqual(skipped, 1)

    def test_카드가_없으면_빈_결과다(self):
        candidates, skipped = parse_wanted_list("<html><body></body></html>")

        self.assertEqual(candidates, [])
        self.assertEqual(skipped, 0)


if __name__ == "__main__":
    unittest.main()
