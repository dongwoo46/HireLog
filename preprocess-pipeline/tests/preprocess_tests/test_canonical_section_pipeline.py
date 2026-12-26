# tests/preprocess_tests/test_canonical_section_pipeline.py
#
# LLM 없이 저장하므로 여기서 버린 줄은 공고에서 영영 사라짐

import unittest

from preprocess.worker.pipeline.canonical_section_pipeline import CanonicalSectionPipeline


def _lines(name, count):
    return [f"{name} {i}번째 줄" for i in range(count)]


class JobSummaryCanonicalMapTest(unittest.TestCase):

    def convert(self, canonical_map):
        return CanonicalSectionPipeline().to_jobsummary_canonical_map(canonical_map)

    def test_구역이_길어도_줄을_버리지_않는다(self):
        source = {
            zone: _lines(zone, 40)
            for zone in (
                "responsibilities", "requirements", "preferred", "process", "application_guide",
                "intro", "company", "skills", "recruitment_process", "experience",
                "benefits", "location", "employment_type", "application_questions", "others",
            )
        }
        result = self.convert(source)

        self.assertEqual(
            {line for lines in source.values() for line in lines},
            {line for lines in result.values() for line in lines},
        )

    def test_혜택은_기타가_아니라_혜택_구역으로_넘긴다(self):
        result = self.convert({"benefits": ["식대 지원"], "location": ["서울 강남구"]})

        self.assertEqual({"benefits": ["식대 지원"], "etc": ["서울 강남구"]}, result)

    def test_제목으로_다시_찾은_자격요건도_줄을_버리지_않는다(self):
        found = _lines("조건", 40)
        result = self.convert({"others": ["자격요건", *found]})

        self.assertEqual(found, result["requirements"])


if __name__ == "__main__":
    unittest.main()
