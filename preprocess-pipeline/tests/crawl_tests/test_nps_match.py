# tests/crawl_tests/test_nps_match.py

import unittest

from crawl.nps_match import (
    CompanyClues,
    clues_of,
    is_same_address,
    normalize_name,
    search_names,
    with_former_name,
)

WANTED = {
    "info": {
        "name": "어크로스비",
        "address": {
            "full_location": "서울 관악구 관악로 158, 5층",
            "geo_location": {
                "n_location": {"road_address": "서울특별시 관악구 관악로 158 BS TOWER"}
            },
        },
    },
    "summary": {
        "employee": {"total": 70, "source": "NPS"},
        "detail": {"npsEmployeeCount": 70},
    },
}


class NameTest(unittest.TestCase):
    def test_법인_표시와_띄어쓰기와_영문_별칭이_달라도_같은_이름이다(self):
        same = (
            "라포랩스",
            "주식회사라포랩스(RapportLabsInc.)",
            "(주)라포랩스",
            "（주）라포 랩스",
            "라포랩스㈜",
            "라포랩스 주식회사",
        )
        for name in same:
            with self.subTest(name):
                self.assertEqual(normalize_name(name), "라포랩스")

    def test_이름의_일부만_같으면_다른_이름이다(self):
        self.assertNotEqual(
            normalize_name("주식회사 씨드앤코"), normalize_name("씨드앤")
        )

    def test_괄호_안_이름도_찾을_이름에_넣는다(self):
        self.assertEqual(search_names("와드(캐치테이블)"), ["와드", "캐치테이블"])
        self.assertEqual(search_names("(주)넥슨코리아"), ["넥슨코리아"])
        self.assertEqual(search_names("라포랩스"), ["라포랩스"])
        self.assertEqual(
            search_names("가나 다라(마바)"), ["가나 다라", "가나다라", "마바"]
        )


class FormerNameTest(unittest.TestCase):
    def test_지금_이름으로_없으면_옛_이름으로_찾게_된다(self):
        cases = (
            ("옛회사", ["새회사", "옛회사"]),
            ("(주)옛회사", ["새회사", "옛회사"]),
            ("㈜옛회사(Old)", ["새회사", "옛회사"]),
            ("", ["새회사"]),
            (None, ["새회사"]),
        )
        for former, expected in cases:
            with self.subTest(former=former):
                self.assertEqual(
                    search_names(with_former_name("새회사", former)), expected
                )


class AddressTest(unittest.TestCase):
    def test_시군구와_도로명이_같으면_같은_주소다(self):
        cases = (
            ("서울특별시 관악구 관악로", "서울 관악구 관악로 158, 5층"),
            ("서울특별시 강남구 테헤란로98길", "서울 강남구 테헤란로 98길 8"),
            ("경기도 화성시 동탄구 동탄산단9길", "경기 화성시 동탄산단9길 23-12"),
            ("서울특별시 강남구 테헤란로", "서울 강남구 테헤란로152"),
            ("세종특별자치시  조치원읍 군청로", "세종특별자치시 조치원읍 군청로 95"),
            ("충청북도 청주시 흥덕구 직지대로", "충북 청주시 흥덕구 직지대로 1"),
            ("전남광주통합특별시 북구 첨단과기로", "광주 북구 첨단과기로 1"),
            ("서울특별시 서초구 강남대로53번길", "서초구 강남대로 53번길8 4층"),
            ("서울특별시 서초구 사임당로", "서울시 서초구 사임당로 157, 릿타워"),
            ("서울특별시 종로구 종로", "종로구 종로 1"),
            ("서울특별시 구로구 디지털로", "서울 구로구 디지털로300 지밸리"),
            ("제주특별자치도 제주시 첨단로", "제주시 첨단로 1"),
            ("경기도 광주시 경충대로", "광주시 경충대로 1"),
            ("광주광역시 북구 첨단과기로", "광주시 북구 첨단과기로 1"),
            ("부산광역시 중구 중앙대로", "(48900) 부산 중구 중앙대로 1"),
            ("부산광역시 중구 중앙대로", "48900 부산 중구 중앙대로 1"),
        )
        for workplace, company in cases:
            with self.subTest(workplace):
                self.assertTrue(is_same_address(workplace, company))

    def test_도로나_시군구가_다르면_다른_주소다(self):
        cases = (
            ("서울특별시 강남구 테헤란로", "서울 강남구 테헤란로98길 8"),
            ("서울특별시 강남구 테헤란로98길", "서울 강남구 테헤란로 152"),
            ("서울특별시 중구 중앙로", "대전 서구 중앙로 1"),
            ("대전광역시 중구 중앙로", "부산 중구 중앙로 10"),
            ("대전광역시 중구 중앙로", "중구 중앙로 10"),
            ("경기도 성남시 분당구 중앙로", "경기 성남시 수정구 중앙로 1"),
            ("경상북도 고성군 중앙로", "경남 고성군 중앙로 1"),
            ("서울특별시 관악구 관악로", "서울 관악구 남관악로 1"),
            ("서울특별시 종로구 세종대로", "서울 중구 세종대로 1"),
            ("서울특별시 구로구 디지털로", "서울 금천구 디지털로 1"),
            ("서울특별시 중구 세종대로", "서울 종로구 세종대로 1"),
            ("광주광역시 북구 중앙로", "경기 광주시 중앙로 1"),
            ("광주광역시 북구 중앙로", "광주시 서구 중앙로 1"),
            ("서울특별시 관악구", "서울 관악구 관악로 1"),
            ("서울특별시 관악구 관악로", ""),
        )
        for workplace, company in cases:
            with self.subTest(workplace):
                self.assertFalse(is_same_address(workplace, company))


class CluesTest(unittest.TestCase):
    def test_원티드_원본에서_주소와_국민연금_사원_수를_읽는다(self):
        self.assertEqual(
            clues_of(WANTED),
            CompanyClues(
                (
                    "서울 관악구 관악로 158, 5층",
                    "서울특별시 관악구 관악로 158 BS TOWER",
                ),
                70,
            ),
        )

    def test_국민연금이_아닌_사원_수는_쓰지_않는다(self):
        payload = {
            "info": {"address": None},
            "summary": {"employee": {"total": 52, "source": "EI"}, "detail": None},
        }

        self.assertEqual(clues_of(payload), CompanyClues((), None))
        self.assertEqual(
            clues_of({"info": {}, "summary": None}), CompanyClues((), None)
        )

    def test_열_명보다_적으면_사원_수가_같아도_근거가_아니다(self):
        self.assertTrue(CompanyClues((), 10).has_same_employees([12, 10]))
        self.assertFalse(CompanyClues((), 10).has_same_employees([11]))
        self.assertFalse(CompanyClues((), 9).has_same_employees([9]))
        self.assertFalse(CompanyClues((), None).has_same_employees([10]))


if __name__ == "__main__":
    unittest.main()
