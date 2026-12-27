# tests/crawl_tests/test_content_hash.py

import copy
import unittest
from typing import Any, Dict

from crawl.content_hash import content_hash

PAYLOAD: Dict[str, Any] = {
    "intro": "소개",
    "main_tasks": "업무",
    "requirements": "요건",
    "preferred_points": "우대",
    "benefits": "복지",
    "hire_rounds": "절차",
    "due_time": "2027-01-31",
    "career": {"annual_from": 3, "annual_to": 100},
    "address": {"location": "서울", "full_location": "서울시 서초구"},
    "is_remote_work": False,
    "status": "active",
    "view_count": 10,
}


class ContentHashTest(unittest.TestCase):
    def test_조회수와_모집_상태와_키_순서는_해시를_바꾸지_않는다(self):
        reordered = dict(reversed(list(PAYLOAD.items())))
        reordered["view_count"] = 999
        reordered["status"] = "close"

        self.assertEqual(content_hash(reordered), content_hash(PAYLOAD))

    def test_본문_마감일_경력_근무지_원격이_바뀌면_해시가_바뀐다(self):
        changes = {
            "intro": "새 소개",
            "main_tasks": "새 업무",
            "requirements": "새 요건",
            "preferred_points": "새 우대",
            "benefits": "새 복지",
            "hire_rounds": "새 절차",
            "due_time": None,
            "career": {"annual_from": 5, "annual_to": 100},
            "address": {"location": "경기", "full_location": "경기도"},
            "is_remote_work": True,
        }
        for key, value in changes.items():
            with self.subTest(key):
                changed = copy.deepcopy(PAYLOAD)
                changed[key] = value

                self.assertNotEqual(content_hash(changed), content_hash(PAYLOAD))

    def test_DB_에_넣을_수_있는_64자_16진수다(self):
        self.assertRegex(content_hash({}), "^[0-9a-f]{64}$")
