# tests/crawl_tests/test_wanted_filter.py
#
# 실행: PYTHONPATH=src python -m unittest discover -s tests -p "test_*.py"

import unittest

from crawl.wanted_filter import FilterReason, first_filter


# 2026-12-26 원티드 분류 데이터의 직무 ID
_IDS = {
    "서버 개발자": 872,
    "C,C++ 개발자": 900,
    "임베디드 개발자": 658,
    "QA,테스트 엔지니어": 676,
    "PM·PO": 559,
    "서비스 기획자": 565,
    "데이터 분석가": 656,
    "AX 컨설턴트": 10809,
    "사업개발·기획자": 564,
}


def _payload(
    position="백엔드 개발자",
    parent=518,
    tags=("서버 개발자",),
    location="서울",
    remote=False,
):
    return {
        "position": position,
        "category_tag": {
            "parent_tag": {"id": parent, "text": ""},
            "child_tags": [{"id": _IDS.get(text, 0), "text": text} for text in tags],
        },
        "address": {"location": location},
        "is_remote_work": remote,
    }


class FirstFilterTest(unittest.TestCase):
    def assertPassed(self, **kwargs):
        self.assertIsNone(first_filter(_payload(**kwargs)))

    def assertExcluded(self, reason, **kwargs):
        self.assertEqual(first_filter(_payload(**kwargs)), reason)

    def test_최소_연차가_5년_이상이면_제외한다(self):
        for years in (5, 8):
            with self.subTest(years=years):
                payload = {
                    **_payload(),
                    "career": {"annual_from": years, "annual_to": 100},
                }
                self.assertEqual(first_filter(payload), FilterReason.SENIOR_CAREER)

    def test_최소_연차가_5년_미만이거나_모르면_통과한다(self):
        for career in (
            {"annual_from": 4, "annual_to": 10},
            {"annual_from": 0},
            {},
            None,
        ):
            with self.subTest(career=career):
                self.assertIsNone(first_filter({**_payload(), "career": career}))

    def test_서울_경기_백엔드는_통과한다(self):
        self.assertPassed()
        for location in ("경기", "판교", "전국"):
            with self.subTest(location=location):
                self.assertPassed(location=location)

    def test_서울_경기_밖은_제외하고_원격은_통과한다(self):
        self.assertExcluded(FilterReason.LOCATION, location="부산")
        self.assertPassed(location="부산", remote=True)

    def test_지역을_모르면_통과한다(self):
        self.assertPassed(location=None)
        self.assertPassed(location="")

    def test_프론트_모바일_전담은_제외한다(self):
        self.assertExcluded(
            FilterReason.FRONTEND_MOBILE_ONLY,
            position="React 개발자",
            tags=("프론트엔드 개발자",),
        )
        self.assertExcluded(
            FilterReason.FRONTEND_MOBILE_ONLY,
            position="앱 개발자",
            tags=("안드로이드 개발자", "iOS 개발자"),
        )

    def test_백엔드를_함께_하면_통과한다(self):
        self.assertPassed(
            position="웹 개발자", tags=("프론트엔드 개발자", "서버 개발자")
        )
        self.assertPassed(position="풀스택 개발자", tags=("프론트엔드 개발자",))

    def test_제목에_백엔드나_데이터_일이_있으면_프론트_모바일_분류여도_통과한다(self):
        for position, tags in (
            ("웹 개발자 (BE/FE)", ("프론트엔드 개발자",)),
            ("BE개발자", ("프론트엔드 개발자",)),
            ("Be/Fe 개발자 (프론트)", ("프론트엔드 개발자",)),
            ("백 엔드/프론트 개발자", ("프론트엔드 개발자",)),
            ("백-엔드, iOS 개발자", ("iOS 개발자",)),
            ("Frontend, Node.js 개발자", ("프론트엔드 개발자",)),
            ("React, NestJS 개발자", ("프론트엔드 개발자",)),
            ("Java/Spring · React Native 개발자", ("안드로이드 개발자",)),
            ("API 개발 및 앱 개발", ("안드로이드 개발자",)),
            ("모바일 게임 Java 개발자", ()),
            ("모바일 서비스 데이터 엔지니어", ()),
        ):
            with self.subTest(position=position):
                self.assertPassed(position=position, tags=tags)

    def test_비슷한_글자가_있어도_프론트_모바일_전담은_제외한다(self):
        for position in (
            "JavaScript 프론트엔드 개발자",
            "Be the first iOS Engineer",
            "프론트엔드 개발자 (데이터 서비스)",
        ):
            with self.subTest(position=position):
                self.assertExcluded(
                    FilterReason.FRONTEND_MOBILE_ONLY,
                    position=position,
                    tags=("프론트엔드 개발자",),
                )

    def test_분류가_없으면_제목으로_판단한다(self):
        self.assertExcluded(
            FilterReason.FRONTEND_MOBILE_ONLY, position="Frontend Engineer", tags=()
        )
        self.assertPassed(position="Software Engineer", tags=())

    def test_개발과_무관한_직무는_제외한다(self):
        self.assertExcluded(
            FilterReason.NOT_DEVELOPMENT,
            position="퍼포먼스 마케터",
            parent=523,
            tags=("마케터",),
        )

    def test_PO_기획_FDE는_다른_직군이어도_통과한다(self):
        for position in (
            "Product Owner",
            "서비스 기획자",
            "FDE",
            "Forward Deployed Engineer",
            "PO",
        ):
            with self.subTest(position=position):
                self.assertPassed(position=position, parent=507, tags=())

    def test_기획_분류면_제목과_상관없이_통과한다(self):
        self.assertPassed(
            position="결제 서비스 담당", parent=507, tags=("서비스 기획자",)
        )
        self.assertPassed(position="결제 담당", parent=507, tags=("PM·PO", "경영지원"))

    def test_고른_기획_직무만_통과하고_나머지_경영_직무는_제외한다(self):
        for tag in ("데이터 분석가", "AX 컨설턴트"):
            with self.subTest(tag=tag):
                self.assertPassed(position="담당자", parent=507, tags=(tag,))
        self.assertExcluded(
            FilterReason.NOT_DEVELOPMENT,
            position="담당자",
            parent=507,
            tags=("사업개발·기획자",),
        )

    def test_관심_없는_직무만_붙은_공고는_제외한다(self):
        self.assertExcluded(
            FilterReason.UNINTERESTED_JOB,
            position="펌웨어 개발자",
            tags=("C,C++ 개발자", "임베디드 개발자"),
        )

    def test_관심_있는_직무가_하나라도_붙으면_통과한다(self):
        self.assertPassed(position="엔진 개발자", tags=("C,C++ 개발자", "서버 개발자"))

    def test_관심_없는_직무와_프론트만_붙으면_제외한다(self):
        self.assertExcluded(
            FilterReason.FRONTEND_MOBILE_ONLY,
            position="웹 품질 담당",
            tags=("QA,테스트 엔지니어", "프론트엔드 개발자"),
        )

    def test_마케팅_광고_기획은_제외한다(self):
        for position, tag in (
            ("광고 기획자", "광고 기획자(AE)"),
            ("마케팅 기획", "마케터"),
        ):
            with self.subTest(position=position):
                self.assertExcluded(
                    FilterReason.NOT_DEVELOPMENT,
                    position=position,
                    parent=523,
                    tags=(tag,),
                )

    def test_단어_일부가_PO와_같다고_통과시키지_않는다(self):
        self.assertExcluded(
            FilterReason.NOT_DEVELOPMENT, position="Sales Support", parent=530, tags=()
        )

    def test_직군을_모르면_통과한다(self):
        self.assertIsNone(first_filter({"position": "Engineer"}))


if __name__ == "__main__":
    unittest.main()
