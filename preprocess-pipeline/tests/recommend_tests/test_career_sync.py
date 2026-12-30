# tests/recommend_tests/test_career_sync.py
#
# 시험 자료는 모두 지어낸 내용

import hashlib
import json
import tempfile
import unittest
from pathlib import Path

from recommend.career_sync import (
    MAX_BATCH_BYTES,
    LocalFile,
    SyncError,
    collect,
    refresh_profile,
    require_https,
    sync,
)


class FakeServer:
    """서버처럼 해시가 같은 파일은 다시 요청하지 않음."""

    def __init__(self):
        self.saved = {}
        self.bodies = []
        self.uploaded = []

    def send(self, method, path, body):
        self.bodies.append(body)
        files = json.loads(body)["files"]
        if path == "/api/career-sync/documents":
            for file in files:
                digest = hashlib.sha256(file["content"].encode()).hexdigest()
                self.saved[file["kind"], file["path"]] = digest
                self.uploaded.append(file["path"])
            return None
        listed = {(f["kind"], f["path"]): f["sha256"] for f in files}
        gone = [key for key in self.saved if key not in listed]
        for key in gone:
            del self.saved[key]
        upload = [
            {"kind": kind, "path": name}
            for (kind, name), digest in listed.items()
            if self.saved.get((kind, name)) != digest
        ]
        return {"upload": upload, "deleted": len(gone)}


class CareerSyncTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        root = Path(folder.name)
        self.career = root / "career-log"
        self.problem = root / "problem-log"
        for path in ("jds", "entries", "priorities", "resumes"):
            (self.career / path).mkdir(parents=True)
        (self.problem / "entries").mkdir(parents=True)
        self.write("entries/a.md", "예시 기록")
        self.write("jds/alpha.md", "예시 공고")
        self.write("priorities/common-map.json", "[]")
        self.write("entries/p.md", "예시 문제", base=self.problem)
        self.server = FakeServer()

    def write(self, name, text, base=None):
        ((base or self.career) / name).write_text(text, encoding="utf-8")

    def run_sync(self):
        return sync(collect(self.career, self.problem).files, self.server.send)

    def test_허용한_폴더와_파일만_읽는다(self):
        self.write("resumes/me.md", "예시 이력서")
        self.write("accounts.txt", "예시 계정")
        self.write("priorities/ranking-alpha.md", "예시 순위")

        files = collect(self.career, self.problem).files

        self.assertEqual(
            [(f.kind, f.path) for f in files],
            [
                ("CAREER_LOG", "entries/a.md"),
                ("INTEREST_POSTING", "jds/alpha.md"),
                ("TOPIC_GAP", "priorities/common-map.json"),
                ("PROBLEM", "entries/p.md"),
            ],
        )

    def test_바뀐_파일만_올린다(self):
        self.run_sync()
        self.server.uploaded.clear()
        self.write("entries/a.md", "고친 기록")

        report = self.run_sync()

        self.assertEqual(self.server.uploaded, ["entries/a.md"])
        self.assertEqual((report.uploaded, report.deleted), (1, 0))

    def test_지운_파일은_삭제_건수로_돌아온다(self):
        self.write("entries/b.md", "남는 기록")
        self.run_sync()
        (self.career / "entries/a.md").unlink()

        self.assertEqual(self.run_sync().deleted, 1)

    def test_비밀값_모양이_든_파일은_올리지_않고_센다(self):
        # 비밀값 검사기에 걸리지 않게 나눠 적음
        samples = [
            "-----BEGIN " + "PRIVATE KEY-----",
            "AKIA" + "ABCDEFGHIJKLMNOP",
            "ghp_" + "a1" * 18,
            "password" + " = 'q1w2e3r4t5'",
            "postgres://app:" + "s3cretpass@db:5432/x",
        ]
        for index, sample in enumerate(samples):
            self.write(f"entries/secret{index}.md", f"앞 {sample} 뒤")

        collected = collect(self.career, self.problem)
        sync(collected.files, self.server.send)

        self.assertEqual(collected.secrets, len(samples))
        self.assertNotIn("secret", " ".join(self.server.uploaded))

    def test_마크다운과_흔한_표기의_비밀값도_뺀다(self):
        word = "q1w2" + "e3r4t5"
        samples = [
            f"password: `{word}`",
            f"**password**: {word}",
            f"| 비밀번호 | {word} |",
            f"password={word}.",
            f"password={word}로 접속",
            f"비밀번호는 {word}",
            f"AWS_SECRET_ACCESS_KEY={word}",
            f"SECRET_KEY={word}",
            f"HIRELOG_CAREER_SYNC_KEY={word}",
            f"ENCRYPTION_KEY={word}",
            f"pwd={word}",
            f"password:\n  {word}",
            f"token =\n```\n{word}",
            f"DB_PASS={word}",
            f"accessKey={word}",
            f"privateKey: {word}",
            f"credentials: {word}",
            f"비번: {word}",
            f"암호: {word}",
            f"토큰: {word}",
            f"`password` 는 {word}",
            f"비밀번호 는 {word}",
            f"password: <{word}>",
            f"password: {word}(운영)",
            f"--password {word}",
            "password: Ab1$cd.ef2gh",
            "Authorization: Bearer " + "abc123" * 5,
            "redis://:" + word + "@cache:6379",
            "ASIA" + "ABCDEFGHIJKLMNOP",
            "sk_live_" + "a1" * 12,
            "glpat-" + "a1" * 12,
            "GOCSPX-" + "a1" * 12,
            "npm_" + "a1" * 18,
            "https://hooks.slack.com/services/" + "T000/B000/XXXXXXXXXXXXXXXX",
            "-----BEGIN PGP " + "PRIVATE KEY BLOCK-----",
        ]
        for index, sample in enumerate(samples):
            self.write(f"entries/form{index}.md", f"앞 {sample}\n뒤")

        collected = collect(self.career, self.problem)
        missed = [
            samples[int(Path(f.path).stem[4:])]
            for f in collected.files
            if "form" in f.path
        ]

        self.assertEqual(missed, [])

    def test_설정_이름만_말하는_글은_비밀값이_아니다(self):
        self.write(
            "entries/a.md",
            "password: 해시로 저장. token = request.token\n"
            "token = issueToken2(member) 뒤 idempotency-key: order-2024-001\n"
            "| 토큰 | 만료 30분 | Bearer 방식 |\n"
            "CACHE_KEY=job_v2_list\nPRIMARY_KEY: idx_user_v2\n"
            "| tokens | gpt-4o-mini |\ntokenizer: bge-m3-korean\n"
            "암호화: AES-256-GCM\ncompass_pass_rate: v2-beta-01\n"
            "token = getToken2()\n",
        )

        self.assertEqual(collect(self.career, self.problem).secrets, 0)

    def test_묶음은_1MB_를_넘지_않는다(self):
        for index in range(5):
            self.write(f"entries/big{index}.md", "가" * 100_000)

        self.run_sync()

        self.assertTrue(
            all(len(body) <= MAX_BATCH_BYTES for body in self.server.bodies)
        )
        self.assertEqual(len(self.server.uploaded), 9)

    def test_혼자서_1MB_를_넘는_파일은_남기고_나머지를_올린다(self):
        self.write("entries/huge.md", "x" * MAX_BATCH_BYTES)

        report = self.run_sync()

        self.assertEqual((report.uploaded, report.oversized), (4, 1))

    def test_폴더가_없으면_목록을_보내지_않는다(self):
        (self.problem / "entries/p.md").unlink()
        (self.problem / "entries").rmdir()

        with self.assertRaises(SyncError):
            collect(self.career, self.problem)

    def test_UTF8_이_아닌_파일이_있으면_내용_없이_실패한다(self):
        (self.career / "entries/b.md").write_bytes("비밀 문장".encode("cp949"))

        with self.assertRaises(SyncError) as caught:
            collect(self.career, self.problem)

        self.assertNotIn("b.md", str(caught.exception))

    def test_https_주소만_받는다(self):
        self.assertEqual(require_https("https://example.com/"), "https://example.com")
        for url in ("http://example.com", "example.com", ""):
            with self.assertRaises(SyncError):
                require_https(url)

    def test_올린_뒤_목록을_다시_보내_남은_것이_없음을_확인한다(self):
        self.run_sync()

        last = json.loads(self.server.bodies[-1])["files"]
        self.assertEqual(len(last), 4)
        self.assertIn("sha256", last[0])

    def test_올렸다는데_서버가_다시_달라고_하면_실패한다(self):
        def send(method, path, body):
            if method == "PUT":
                return None
            return {
                "upload": [{"kind": "CAREER_LOG", "path": "entries/a.md"}],
                "deleted": 0,
            }

        with self.assertRaises(SyncError):
            sync(collect(self.career, self.problem).files, send)


class RefreshProfileTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.state = Path(folder.name) / "profile.sha256"
        self.sent = []
        self.built = 0

    def build(self):
        self.built += 1
        return b"{}"

    def send(self, method, path, body):
        self.sent.append((method, path, body))

    def refresh(self, posting="예시 공고", log="예시 기록", send=None):
        files = [
            LocalFile("CAREER_LOG", "entries/a.md", log),
            LocalFile("INTEREST_POSTING", "jds/alpha.md", posting),
        ]
        return refresh_profile(files, self.state, self.build, send or self.send)

    def test_처음에는_만들어_올린다(self):
        self.assertTrue(self.refresh())
        self.assertEqual(self.sent, [("PUT", "/api/career-sync/profile", b"{}")])

    def test_관심_공고가_그대로면_기록이_바뀌어도_만들지_않는다(self):
        self.refresh()

        self.assertFalse(self.refresh(log="고친 기록"))
        self.assertEqual(self.built, 1)

    def test_관심_공고가_바뀌면_다시_올린다(self):
        self.refresh()

        self.assertTrue(self.refresh(posting="고친 공고"))
        self.assertEqual(self.built, 2)

    def test_올리기에_실패하면_다음에_다시_시도한다(self):
        def refuse(method, path, body):
            raise SyncError("거절")

        with self.assertRaises(SyncError):
            self.refresh(send=refuse)

        self.assertTrue(self.refresh())


if __name__ == "__main__":
    unittest.main()
