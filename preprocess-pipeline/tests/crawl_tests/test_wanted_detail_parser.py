# tests/crawl_tests/test_wanted_detail_parser.py
#
# 실행: PYTHONPATH=src python -m unittest discover -s tests -p "test_*.py"

import json
import unittest

from crawl.wanted_detail_parser import (
    KNOWN_PAYLOAD_KEYS,
    DetailParseError,
    parse_wanted_detail,
)

JOB_ID = 405043


def _payload(**overrides):
    payload: dict[str, object] = {key: None for key in KNOWN_PAYLOAD_KEYS}
    payload.update(
        id=JOB_ID,
        position="Data Engineer",
        company={"company_id": 1, "company_name": "회사"},
        main_tasks="• 업무",
        requirements="• 요건",
        intro="$53",
        confirm_time="2026-12-24",
    )
    payload.update(overrides)
    return payload


def _page(payload, texts=None, tags_html="", split_at=40):
    texts = {"53": "소개 글\n둘째 줄"} if texts is None else texts
    stream = ""
    for key, text in texts.items():
        stream += f"{key}:T{len(text.encode()):x},{text}"
    row = json.dumps(["$", "div", None, {"initialData": payload}], ensure_ascii=False)
    stream += f"48:{row}\n"
    chunks = [stream[:split_at], stream[split_at:]]
    scripts = "".join(
        f"<script>self.__next_f.push([1,{json.dumps(chunk, ensure_ascii=False)}])</script>"
        for chunk in chunks
    )
    return f"<html><body>{tags_html}{scripts}</body></html>"


def _tags(kind, *names):
    items = "".join(f"<li><span>{name}</span></li>" for name in names)
    return f'<article class="x_{kind}"><h2>제목</h2><ul class="x_{kind}__list">{items}</ul></article>'


class WantedDetailParserTest(unittest.TestCase):

    def test_모든_항목을_그대로_담는다(self):
        detail = parse_wanted_detail(_page(_payload()), JOB_ID)

        self.assertEqual(set(detail.payload), set(KNOWN_PAYLOAD_KEYS))
        self.assertEqual(detail.payload["confirm_time"], "2026-12-24")
        self.assertEqual(detail.url, "https://www.wanted.co.kr/wd/405043")

    def test_참조로_분리된_긴_본문을_실제_글로_바꾼다(self):
        detail = parse_wanted_detail(_page(_payload()), JOB_ID)

        self.assertEqual(detail.payload["intro"], "소개 글\n둘째 줄")

    def test_찾지_못한_참조가_남으면_실패한다(self):
        with self.assertRaisesRegex(DetailParseError, r"\$99"):
            parse_wanted_detail(_page(_payload(benefits="$99")), JOB_ID)

    def test_다른_행의_안쪽을_가리키는_참조를_따라간다(self):
        payload = _payload(address="$48:3:initialData:company")

        detail = parse_wanted_detail(_page(payload), JOB_ID)

        self.assertEqual(detail.payload["address"]["company_name"], "회사")

    def test_풀지_못하는_참조는_글로_저장하지_않고_실패한다(self):
        for value in ("$48:3:nowhere", "$L77", "$@5", "$D2026-12-26T00:00:00.000Z"):
            with self.subTest(value), self.assertRaises(DetailParseError):
                parse_wanted_detail(_page(_payload(address=value)), JOB_ID)

    def test_달러_금액은_참조로_보지_않는다(self):
        detail = parse_wanted_detail(_page(_payload(benefits="$100 지원")), JOB_ID)

        self.assertEqual(detail.payload["benefits"], "$100 지원")

    def test_필수_항목이_비면_실패한다(self):
        for key in ("position", "main_tasks", "requirements"):
            with self.subTest(key=key):
                with self.assertRaisesRegex(DetailParseError, key):
                    parse_wanted_detail(_page(_payload(**{key: ""})), JOB_ID)
        with self.assertRaisesRegex(DetailParseError, "company_name"):
            parse_wanted_detail(_page(_payload(company={})), JOB_ID)

    def test_다른_공고의_데이터면_실패한다(self):
        with self.assertRaises(DetailParseError):
            parse_wanted_detail(_page(_payload()), 1)

    def test_공고_데이터가_없으면_실패한다(self):
        with self.assertRaises(DetailParseError):
            parse_wanted_detail("<html></html>", JOB_ID)

    def test_데이터가_중간에_잘리면_실패한다(self):
        cut_row = "<script>self.__next_f.push([1,\"48:{\\\"id\\\": 4050\"])</script>"
        broken_script = '<script>self.__next_f.push([1,"48:{" oops])</script>'

        for page in (cut_row, broken_script):
            with self.subTest(page=page):
                with self.assertRaisesRegex(DetailParseError, "broken"):
                    parse_wanted_detail(page, JOB_ID)

    def test_모듈_선언_행은_건너뛴다(self):
        page = _page(_payload(), texts={"53": "소개"}).replace('"53:', '"1:I[1,x]\\n53:', 1)

        self.assertEqual(parse_wanted_detail(page, JOB_ID).payload["intro"], "소개")

    def test_늘거나_사라진_항목을_알려준다(self):
        payload = _payload(new_field=1)
        del payload["visa_information"]

        detail = parse_wanted_detail(_page(payload), JOB_ID)

        self.assertEqual(detail.added_keys, ("new_field",))
        self.assertEqual(detail.removed_keys, ("visa_information",))
        self.assertEqual(detail.payload["new_field"], 1)

    def test_화면의_회사_태그와_기술_스택을_읽는다(self):
        tags = _tags("JobSkillTags", "Kotlin", "Kafka") + _tags("CompanyTags", "스톡옵션")

        detail = parse_wanted_detail(_page(_payload(), tags_html=tags), JOB_ID)

        self.assertEqual(detail.skill_tags, ("Kotlin", "Kafka"))
        self.assertEqual(detail.company_tags, ("스톡옵션",))

    def test_태그_영역이_없으면_빈_값이다(self):
        detail = parse_wanted_detail(_page(_payload()), JOB_ID)

        self.assertEqual(detail.skill_tags, ())
        self.assertEqual(detail.company_tags, ())

    def test_태그가_아직_로딩_중이면_실패한다(self):
        loading = '<article class="x_CompanyTags"><div class="x_CompanyTags__Dimmed"></div></article>'

        with self.assertRaisesRegex(DetailParseError, "loading"):
            parse_wanted_detail(_page(_payload(), tags_html=loading), JOB_ID)


if __name__ == "__main__":
    unittest.main()
