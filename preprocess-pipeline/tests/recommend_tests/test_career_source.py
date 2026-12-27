# tests/recommend_tests/test_career_source.py
#
# 시험 자료는 모두 지어낸 내용

import json
import tempfile
import unittest
from pathlib import Path

from recommend.career_source import (
    read_career_lines,
    read_interest_lines,
    read_interest_skills,
    read_topic_needs,
)

POSTING = """# 예시 공고

| 번호 | 내용 | 구분 | 점수 | 근거 | 주제 |
|---|---|---|---|---|---|
| W1 | 예시 주문 서버를 개발합니다 | 업무 | 1 | - | 대용량·동시성, 스택:Kafka |
| Q1 | 예시 배치 운영 경험 | 자격 | 2 | - | !정합성, W2 |
| P1 | 예시 우대 항목 | 우대 | 2 | - | 모르는주제 |
| C1 | 예시 문화 항목 | 문화 | - | - | 배움 |
"""


class CareerSourceTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.base = Path(folder.name)
        for name in ("jds", "entries", "priorities"):
            (self.base / name).mkdir()
        self.write("jds/alpha-server.md", POSTING)

    def write(self, name, text):
        (self.base / name).write_text(text, encoding="utf-8")

    def test_업무와_자격과_우대_줄만_주제와_함께_읽는다(self):
        lines = read_interest_lines(self.base)

        self.assertEqual([line.kind for line in lines], ["업무", "자격", "우대"])
        self.assertEqual(lines[0].text, "예시 주문 서버를 개발합니다")
        self.assertEqual(
            [line.topics for line in lines],
            [{"SCALE_CONCURRENCY"}, {"CONSISTENCY"}, set()],
        )
        self.assertEqual({line.company for line in lines}, {"alpha"})

    def test_커리어_기록은_한_줄_요약을_쓰고_없으면_제목을_쓴다(self):
        self.write(
            "entries/a.md", "# 제목 하나\n\n## 한 줄 요약\n\n예시 요약 문장\n\n본문"
        )
        self.write("entries/b.md", "# 제목 둘\n\n본문")
        self.write("entries/c.md", "본문만 있음")

        self.assertEqual(read_career_lines(self.base), ["예시 요약 문장", "제목 둘"])

    def test_관심_공고_원문에_나온_기술을_공고_수로_센다(self):
        original = "\n## 공고 원문\n\nKotlin과 Kafka 를 씁니다. 예시회사\n"
        self.write("jds/alpha-server.md", POSTING + original + "\n## 메모\n\nRedis\n")
        self.write("jds/beta-server.md", POSTING + original.replace("Kafka", "kotlin"))

        self.assertEqual(read_interest_skills(self.base), [("kotlin", 2), ("kafka", 1)])

    def test_주제별_요구와_부족을_0에서_1로_맞춘다(self):
        self.write("jds/beta-server.md", POSTING.replace("!정합성", "대용량·동시성"))
        rows = [
            {"topic": "대용량·동시성", "weight": 10, "gap": 30},
            {"topic": "!정합성, 배움", "weight": 10, "gap": 15},
        ]
        self.write("priorities/common-map.json", json.dumps(rows))

        needs = {need.topic: need for need in read_topic_needs(self.base)}

        self.assertEqual(
            (needs["SCALE_CONCURRENCY"].demand, needs["SCALE_CONCURRENCY"].gap),
            (1.0, 1.0),
        )
        self.assertEqual(
            (needs["CONSISTENCY"].demand, needs["CONSISTENCY"].gap), (0.5, 0.5)
        )
        self.assertEqual((needs["LEARNING"].demand, needs["LEARNING"].gap), (0.0, 0.5))
        self.assertEqual(len(needs), 18)


if __name__ == "__main__":
    unittest.main()
