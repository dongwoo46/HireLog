# tests/crawl_tests/test_database.py

import logging
import unittest
from unittest import mock

from psycopg.conninfo import conninfo_to_dict

from crawl import database, main
from utils.logger import setup_logging


def _env(**values):
    return mock.patch.dict("os.environ", values, clear=True)


class ReadDsnTest(unittest.TestCase):

    def test_전용_DSN이_있으면_그_값을_쓴다(self):
        with _env(CRAWL_DB_DSN="host=crawl", DB_URL="jdbc:postgresql://api/db"):
            self.assertEqual(database.read_dsn(), "host=crawl")

    def test_전용_DSN이_없으면_API_의_DB_설정을_쓴다(self):
        with _env(
            DB_URL="jdbc:postgresql://10.0.0.1:6432/hirelog?prepareThreshold=0&sslmode=disable",
            DB_USERNAME="app",
            DB_PASSWORD="p@ss w'ord/%#",
        ):
            self.assertEqual(
                conninfo_to_dict(database.read_dsn()),
                {
                    "host": "10.0.0.1",
                    "port": "6432",
                    "dbname": "hirelog",
                    "user": "app",
                    "password": "p@ss w'ord/%#",
                    "sslmode": "disable",
                },
            )

    def test_아무_설정도_없으면_빈_값이다(self):
        with _env():
            self.assertEqual(database.read_dsn(), "")

    def test_DB_URL이_잘못되면_내용을_로그에_남기지_않고_2로_끝난다(self):
        for bad in ("mysql://s3cret/db", "jdbc:postgresql://host:s3cret/db"):
            with self.subTest(url=bad), _env(
                DB_URL=bad, DB_USERNAME="app", DB_PASSWORD="pw"
            ), self.assertLogs(
                "crawl.main", level="ERROR"
            ) as logs:
                self.assertEqual(main.run(), main.EXIT_CONFIG)
                self.assertTrue(all(r.exc_info is None for r in logs.records))
                self.assertNotIn("s3cret", "\n".join(logs.output))

    def test_DB_계정이나_비밀번호가_없으면_2로_끝난다(self):
        url = "jdbc:postgresql://host/db"
        for values in ({"DB_USERNAME": "app"}, {"DB_PASSWORD": "pw"}):
            with self.subTest(values=list(values)), _env(DB_URL=url, **values):
                self.assertEqual(main.run(), main.EXIT_CONFIG)


class ConnectTest(unittest.TestCase):

    def test_DEBUG에서도_드라이버가_접속_주소를_로그에_남기지_않는다(self):
        root = logging.getLogger()
        handlers, level = root.handlers[:], root.level
        self.addCleanup(root.setLevel, level)
        self.addCleanup(setattr, root, "handlers", handlers)

        setup_logging("DEBUG")

        self.assertFalse(logging.getLogger("psycopg").isEnabledFor(logging.DEBUG))

    def test_서버_쪽_prepared_statement를_만들지_않는다(self):
        with mock.patch.object(database.psycopg, "connect") as connect:
            database.connect("host=db")

        connect.assert_called_once_with(
            "host=db", connect_timeout=10, prepare_threshold=None
        )
