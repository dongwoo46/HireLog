# tests/crawl_tests/test_wanted_filter.py
#
# 실행: PYTHONPATH=src python -m unittest discover -s tests -p "test_*.py"

import unittest

from crawl.wanted_filter import FilterReason, first_filter


def _payload(position="백엔드 개발자", parent=518, tags=("서버 개발자",), location="서울", remote=False):
    return {
        "position": position,
        "category_tag": {
            "parent_tag": {"id": parent, "text": ""},
            "child_tags": [{"id": i, "text": text} for i, text in enumerate(tags)],
        },
        "address": {"location": location},
        "is_remote_work": remote,
    }


class FirstFilterTest(unittest.TestCase):

    def assertPassed(self, **kwargs):
        self.assertIsNone(first_filter(_payload(**kwargs)))

    def assertExcluded(self, reason, **kwargs):
        self.assertEqual(first_filter(_payload(**kwargs)), reason)

    def test_서울_경기_백엔드는_통과한다(self):
        self.assertPassed()
        self.assertPassed(location="경기")

    def test_서울_경기_밖은_제외하고_원격은_통과한다(self):
        self.assertExcluded(FilterReason.LOCATION, location="부산")
        self.assertPassed(location="부산", remote=True)

    def test_지역을_모르면_통과한다(self):
        self.assertPassed(location=None)
        self.assertPassed(location="")

    def test_프론트_모바일_전담은_제외한다(self):
        self.assertExcluded(
            FilterReason.FRONTEND_MOBILE_ONLY, position="React 개발자", tags=("프론트엔드 개발자",)
        )
        self.assertExcluded(
            FilterReason.FRONTEND_MOBILE_ONLY,
            position="앱 개발자",
            tags=("안드로이드 개발자", "iOS 개발자"),
        )

    def test_백엔드를_함께_하면_통과한다(self):
        self.assertPassed(position="웹 개발자", tags=("프론트엔드 개발자", "서버 개발자"))
        self.assertPassed(position="풀스택 개발자", tags=("프론트엔드 개발자",))

    def test_분류가_없으면_제목으로_판단한다(self):
        self.assertExcluded(
            FilterReason.FRONTEND_MOBILE_ONLY, position="Frontend Engineer", tags=()
        )
        self.assertPassed(position="Software Engineer", tags=())

    def test_개발과_무관한_직무는_제외한다(self):
        self.assertExcluded(
            FilterReason.NOT_DEVELOPMENT, position="퍼포먼스 마케터", parent=523, tags=("마케터",)
        )

    def test_PO_기획_FDE는_다른_직군이어도_통과한다(self):
        for position in ("Product Owner", "서비스 기획자", "FDE", "Forward Deployed Engineer", "PO"):
            with self.subTest(position=position):
                self.assertPassed(position=position, parent=507, tags=())

    def test_단어_일부가_PO와_같다고_통과시키지_않는다(self):
        self.assertExcluded(
            FilterReason.NOT_DEVELOPMENT, position="Sales Support", parent=530, tags=()
        )

    def test_직군을_모르면_통과한다(self):
        self.assertIsNone(first_filter({"position": "Engineer"}))


if __name__ == "__main__":
    unittest.main()
