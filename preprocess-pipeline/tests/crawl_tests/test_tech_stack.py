# tests/crawl_tests/test_tech_stack.py

import unittest

from crawl.tech_stack import extract_tech_stack


def _names(text):
    return {item["name"] for item in extract_tech_stack({"requirements": text}, ())}


class ExtractTechStackTest(unittest.TestCase):

    def test_조사가_붙어도_찾는다(self):
        self.assertEqual(_names("Python을 쓰고 Kafka로 연동"), {"python", "kafka"})

    def test_다른_표기는_하나로_합친다(self):
        self.assertEqual(_names("py3 와 Python"), {"python"})

    def test_긴_이름의_일부를_다른_기술로_세지_않는다(self):
        self.assertNotIn("java", _names("JavaScript 경험"))
        self.assertNotIn("c", _names("C++ 와 C# 경험"))

    def test_한_글자_기술은_일반_단어와_구분한다(self):
        self.assertEqual(_names("R&D 조직에서 go to market 을 맡음. C레벨 보고"), set())
        self.assertIn("r", _names("R, Python 분석 경험"))
        self.assertIn("go", _names("Go 언어"))

    def test_나온_구역을_함께_남긴다(self):
        result = extract_tech_stack(
            {"requirements": "Redis", "preferred_points": "Redis, Kafka", "benefits": "Java"},
            (),
        )

        self.assertEqual(
            result,
            [
                {"name": "kafka", "sections": ["preferred_points"]},
                {"name": "redis", "sections": ["requirements", "preferred_points"]},
            ],
        )

    def test_원티드_기술_태그는_사전에_없어도_남긴다(self):
        result = extract_tech_stack({"requirements": None}, ("SomeNewTool", "Python3"))

        self.assertEqual(
            result,
            [
                {"name": "python", "sections": ["skill_tags"]},
                {"name": "somenewtool", "sections": ["skill_tags"]},
            ],
        )


if __name__ == "__main__":
    unittest.main()
