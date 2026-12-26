# tests/crawl_tests/test_wanted_company_parser.py

import json
import unittest

from crawl.react_stream import DetailParseError
from crawl.wanted_company_parser import (
    INFO_KEYS,
    SUMMARY_KEYS,
    parse_wanted_company,
)

COMPANY_ID = 28603


def _info(**overrides):
    info = {key: None for key in INFO_KEYS}
    info.update(name="예시회사", wantedCompanyId=COMPANY_ID, description="소개", regNoHash="hash")
    info.update(overrides)
    return info


def _summary(**overrides):
    summary = {key: {} for key in SUMMARY_KEYS}
    summary["sales"] = {"total": 100, "source": "KODATA", "updatedAt": "2024-12-31"}
    summary.update(overrides)
    return summary


def _query(name, key, data):
    return {"state": {"data": data}, "queryKey": [name, key]}


def _page(*queries):
    row = json.dumps(["$", "div", None, {"state": {"queries": queries}}])
    chunk = json.dumps(f"48:{row}\n")
    return f"<html><script>self.__next_f.push([1,{chunk}])</script></html>"


class WantedCompanyParserTest(unittest.TestCase):

    def test_소개와_수치를_출처와_기준일까지_그대로_담는다(self):
        html = _page(
            _query("companyInfo", str(COMPANY_ID), _info()),
            _query("companySummary", "hash", _summary()),
        )

        company = parse_wanted_company(html, COMPANY_ID)

        self.assertEqual(company.name, "예시회사")
        self.assertEqual(company.payload["info"]["description"], "소개")
        self.assertEqual(
            company.payload["summary"]["sales"],
            {"total": 100, "source": "KODATA", "updatedAt": "2024-12-31"},
        )
        self.assertEqual(company.missing_keys, ())

    def test_수치가_없는_회사는_비워_둔다(self):
        cases = (
            (_info(), [_query("companySummary", "hash", None)]),
            (_info(regNoHash=None), []),
        )
        for info, summary in cases:
            with self.subTest(info=info):
                html = _page(_query("companyInfo", str(COMPANY_ID), info), *summary)
                self.assertIsNone(
                    parse_wanted_company(html, COMPANY_ID).payload["summary"]
                )

    def test_수치가_있어야_할_회사에서_수치를_못_찾으면_저장하지_않고_실패한다(self):
        without_hash = _info()
        del without_hash["regNoHash"]
        cases = (
            (_info(), []),
            (_info(), [_query("companySummary", "other", _summary())]),
            (_info(), [_query("renamed", "hash", _summary())]),
            (without_hash, [_query("companySummary", "hash", _summary())]),
        )
        for info, summary in cases:
            with self.subTest(summary=summary), self.assertRaises(DetailParseError):
                parse_wanted_company(
                    _page(_query("companyInfo", str(COMPANY_ID), info), *summary), COMPANY_ID
                )

    def test_다른_회사거나_이름이_없으면_실패한다(self):
        for info in (_info(wantedCompanyId=1), _info(name=""), None):
            with self.subTest(info=info), self.assertRaises(DetailParseError):
                parse_wanted_company(
                    _page(_query("companyInfo", str(COMPANY_ID), info)), COMPANY_ID
                )

    def test_화면에_쓰는_항목이_사라지면_알린다(self):
        info = _info()
        del info["description"]
        summary = _summary()
        del summary["sales"]
        html = _page(
            _query("companyInfo", str(COMPANY_ID), info),
            _query("companySummary", "hash", summary),
        )

        self.assertEqual(
            parse_wanted_company(html, COMPANY_ID).missing_keys,
            ("description", "sales"),
        )
