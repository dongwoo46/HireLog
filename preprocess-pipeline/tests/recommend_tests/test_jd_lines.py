# tests/recommend_tests/test_jd_lines.py

import unittest

from recommend.jd_lines import split_lines


class SplitLinesTest(unittest.TestCase):
    def test_글머리_기호를_떼고_짧은_줄을_버린다(self):
        text = "• 대용량 트래픽을 처리하는 서버 개발\n- 결제 정합성을 지키는 배치 운영\n[주요업무]\n\n"

        self.assertEqual(
            split_lines(text, "제목"),
            ["대용량 트래픽을 처리하는 서버 개발", "결제 정합성을 지키는 배치 운영"],
        )

    def test_쓸_줄이_없으면_제목을_쓴다(self):
        for text in ("", None, "추후 안내"):
            with self.subTest(text=text):
                self.assertEqual(split_lines(text, "백엔드 개발자"), ["백엔드 개발자"])

    def test_특수_줄바꿈에서는_자르지_않는다(self):
        self.assertEqual(
            split_lines("가나다라마바사\u2028아자차카타파하", "제목"),
            ["가나다라마바사\u2028아자차카타파하"],
        )


if __name__ == "__main__":
    unittest.main()
