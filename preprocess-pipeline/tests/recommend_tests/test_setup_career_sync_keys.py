# tests/recommend_tests/test_setup_career_sync_keys.py
#
# 키 만들기와 배포 배선. GitHub 호출은 가짜, 값은 실행마다 새로 만듦

import base64
import stat
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "scripts"))

from setup_career_sync_keys import SECRET_NAMES, gh_secret, setup
from sync_career_documents import read_config

from recommend.career_sync import SyncError

REPO = Path(__file__).resolve().parents[3]
URL = "https://example.com"


class SetupTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.config = Path(folder.name) / "hirelog" / "career-sync.env"
        self.secrets = {}

    def put(self, name, value):
        self.secrets[name] = value

    def test_서버_값_셋을_올리고_맥북_설정에는_동기화_키만_둔다(self):
        setup(self.config, URL, 7, self.put)

        config = read_config(self.config)
        self.assertEqual(set(self.secrets), set(SECRET_NAMES))
        self.assertEqual(self.secrets["HIRELOG_CAREER_SYNC_MEMBER_ID"], "7")
        self.assertEqual(config["HIRELOG_CAREER_SYNC_URL"], URL)
        key = self.secrets["HIRELOG_CAREER_SYNC_KEY"]
        self.assertEqual(config["HIRELOG_CAREER_SYNC_KEY"], key)
        self.assertGreaterEqual(len(key), 32)
        encryption = self.secrets["HIRELOG_CAREER_SYNC_ENCRYPTION_KEY"]
        self.assertEqual(len(base64.b64decode(encryption, validate=True)), 32)
        self.assertNotIn(encryption, self.config.read_text(encoding="utf-8"))

    def test_설정_파일은_본인만_읽는다(self):
        setup(self.config, URL, 7, self.put)

        self.assertEqual(stat.S_IMODE(self.config.stat().st_mode), 0o600)

    def test_설정이_이미_있으면_키를_바꾸지_않는다(self):
        self.config.parent.mkdir(parents=True)
        self.config.write_text("old", encoding="utf-8")

        with self.assertRaises(SyncError):
            setup(self.config, URL, 7, self.put)

        self.assertEqual(self.secrets, {})
        self.assertEqual(self.config.read_text(encoding="utf-8"), "old")

    def test_올리다_실패하면_설정_파일을_남기지_않는다(self):
        def fail(name, value):
            raise SyncError("거절")

        with self.assertRaises(SyncError):
            setup(self.config, URL, 7, fail)

        self.assertFalse(self.config.exists())

    def test_https_가_아니면_아무것도_만들지_않는다(self):
        with self.assertRaises(SyncError):
            setup(self.config, "http://example.com", 7, self.put)

        self.assertEqual(self.secrets, {})
        self.assertFalse(self.config.exists())


class GhSecretTest(unittest.TestCase):
    def test_값은_인자가_아니라_표준입력으로_넘긴다(self):
        with mock.patch("setup_career_sync_keys.subprocess.run") as run:
            gh_secret("NAME", "value-1234")

        self.assertEqual(run.call_args.args[0], ["gh", "secret", "set", "NAME"])
        self.assertEqual(run.call_args.kwargs["input"], "value-1234")

    def test_gh_가_실패하면_이름만_알린다(self):
        failure = subprocess.CalledProcessError(1, "gh")
        with mock.patch("setup_career_sync_keys.subprocess.run", side_effect=failure):
            with self.assertRaises(SyncError) as raised:
                gh_secret("NAME", "value-1234")

        self.assertIn("NAME", str(raised.exception))
        self.assertNotIn("value-1234", str(raised.exception))


class DeployWiringTest(unittest.TestCase):
    """값은 API 컨테이너에만. 다른 컨테이너가 읽는 .env.prod 는 쓰지 않음."""

    def setUp(self):
        compose = REPO / "docker" / "api" / "docker-compose.prod.yml"
        self.services = _services(compose.read_text(encoding="utf-8"))
        workflow = REPO / ".github" / "workflows" / "deploy-api.yml"
        self.workflow = workflow.read_text(encoding="utf-8")

    def test_세_값은_api_두_슬롯에만_넣는다(self):
        for name in SECRET_NAMES:
            line = f"{name}: ${{{name}:-}}"
            holders = [s for s, body in self.services.items() if line in body]
            self.assertEqual(holders, ["api-blue", "api-green"], name)

    def test_배포가_secret_을_compose_로_넘긴다(self):
        deploy = self.workflow.split("- name: Blue-Green Deploy", 1)[1]
        for name in SECRET_NAMES:
            self.assertIn(f"{name}: ${{{{ secrets.{name} }}}}", deploy)
            self.assertIn(f"export {name}", deploy)
        envs = next(line for line in deploy.splitlines() if "envs:" in line)
        for name in SECRET_NAMES:
            self.assertIn(name, envs)


def _services(compose):
    services, current = {}, None
    for line in (
        compose.split("\nservices:\n", 1)[1].split("\nnetworks:\n")[0].split("\n")
    ):
        if line.startswith("  ") and line[2:3].isalpha() and line.endswith(":"):
            current = line.strip()[:-1]
            services[current] = ""
        elif current:
            services[current] += line + "\n"
    return services


if __name__ == "__main__":
    unittest.main()
