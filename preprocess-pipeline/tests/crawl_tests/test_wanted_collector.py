# tests/crawl_tests/test_wanted_collector.py
#
# 브라우저를 띄우지 않는 판정 함수만 시험한다.

import unittest

from crawl.wanted_collector import LIST_URL, is_block_response, is_wanted_host


class ListUrlTest(unittest.TestCase):

    def test_개발_직군_최신순_신입에서_3년차로_고정되어_있다(self):
        self.assertEqual(
            LIST_URL,
            "https://www.wanted.co.kr/wdlist/518"
            "?job_sort=job.latest_order&years=0&years=3",
        )


class WantedHostTest(unittest.TestCase):

    def test_원티드와_하위_도메인만_원티드_호스트다(self):
        self.assertTrue(is_wanted_host("https://www.wanted.co.kr/wdlist"))
        self.assertTrue(is_wanted_host("https://wanted.co.kr/x"))
        self.assertTrue(is_wanted_host("https://static.wanted.co.kr/a.js"))

    def test_이름이_비슷하거나_쿼리에_담긴_URL은_원티드가_아니다(self):
        self.assertFalse(is_wanted_host("https://notwanted.co.kr/x"))
        self.assertFalse(is_wanted_host("https://evil.com/?r=wanted.co.kr"))
        self.assertFalse(is_wanted_host("https://wanted.co.kr.evil.com/x"))


class BlockResponseTest(unittest.TestCase):

    def test_원티드의_403과_429만_차단이다(self):
        self.assertTrue(is_block_response("https://www.wanted.co.kr/wdlist", 403))
        self.assertTrue(is_block_response("https://www.wanted.co.kr/api/x", 429))

    def test_다른_상태코드와_다른_호스트는_차단이_아니다(self):
        self.assertFalse(is_block_response("https://www.wanted.co.kr/wdlist", 200))
        self.assertFalse(is_block_response("https://www.wanted.co.kr/wdlist", 404))
        self.assertFalse(is_block_response("https://cdn.example.com/a.png", 403))


if __name__ == "__main__":
    unittest.main()
