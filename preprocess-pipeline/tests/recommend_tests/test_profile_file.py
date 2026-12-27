# tests/recommend_tests/test_profile_file.py

import base64
import copy
import json
import unittest
from pathlib import Path

import numpy as np

from crawl.tech_stack import tech_names
from recommend.embedding_model import DIMENSION, MODEL_KEY, MODEL_NAME, MODEL_REVISION
from recommend.profile_file import (
    TOPIC_CODES,
    LineVectors,
    ProfileFileError,
    SkillCount,
    TopicClassifier,
    TopicNeed,
    build_profile,
    check_profile,
)


def unit_rows(count):
    rows = np.random.default_rng(3).normal(size=(count, DIMENSION))
    return rows / np.linalg.norm(rows, axis=1, keepdims=True)


def make_profile():
    count = len(TOPIC_CODES)
    return build_profile(
        created_on="2026-12-27",
        vectors=LineVectors(unit_rows(4), unit_rows(3)),
        needs=[TopicNeed(code, 0.5, 0.25) for code in TOPIC_CODES.values()],
        classifier=TopicClassifier(
            mean=np.zeros(DIMENSION),
            scale=np.ones(DIMENSION),
            coefficients=np.zeros((count, DIMENSION)),
            intercepts=np.zeros(count),
        ),
        skills=[SkillCount("kotlin", 3), SkillCount("kafka", 1)],
    )


class ProfileFileTest(unittest.TestCase):
    def setUp(self):
        self.profile = make_profile()

    def assert_rejected(self, change):
        broken = copy.deepcopy(self.profile)
        change(broken)
        with self.assertRaises(ProfileFileError):
            check_profile(broken)

    def test_만든_파일은_검사를_통과한다(self):
        check_profile(self.profile)

        self.assertEqual(self.profile["model"], MODEL_KEY)
        self.assertEqual(MODEL_KEY, f"{MODEL_NAME}@{MODEL_REVISION[:8]}")
        raw = base64.b64decode(self.profile["vectors"]["interestRequirement"])
        self.assertEqual(
            np.frombuffer(raw, dtype="<f2").reshape(-1, DIMENSION).shape, (3, DIMENSION)
        )

    def test_서버_시험과_같은_파일을_받는다(self):
        path = (
            Path(__file__).resolve().parents[3]
            / "hirelog-api/src/test/resources/recommend/career-profile.json"
        )
        check_profile(json.loads(path.read_text(encoding="utf-8")))

    def test_서버가_아는_기술_이름은_사전과_같다(self):
        path = (
            Path(__file__).resolve().parents[3]
            / "hirelog-api/src/main/resources/recommend/skill-names.txt"
        )
        names = path.read_text(encoding="utf-8").split("\n")

        self.assertEqual([name for name in names if name], sorted(tech_names()))

    def test_사전에_없는_기술은_거절한다(self):
        self.assert_rejected(lambda p: p["skills"][0].update(skill="예시회사"))
        self.assert_rejected(lambda p: p["skills"][0].update(skill=["kotlin"]))
        self.assert_rejected(lambda p: p["skills"][0].update(postings=0))
        self.assert_rejected(lambda p: p["skills"][0].update(postings=True))
        self.assert_rejected(lambda p: p["skills"][0].update(sentence="문장"))
        self.assert_rejected(lambda p: p["skills"][1].update(skill="kotlin"))
        self.assert_rejected(lambda p: p.pop("skills"))

    def test_정해지지_않은_칸이_있으면_거절한다(self):
        changes = (
            lambda p: p.update(company="예시회사"),
            lambda p: p["vectors"].update(titles="AAAA"),
            lambda p: p["vectors"].update(career=p["vectors"]["interestWork"]),
            lambda p: p["topics"][0].update(sentence="대용량 처리"),
            lambda p: p["classifier"].update(note="메모"),
        )
        for change in changes:
            self.assert_rejected(change)

    def test_빠진_칸이_있으면_거절한다(self):
        self.assert_rejected(lambda p: p["vectors"].pop("interestWork"))
        self.assert_rejected(lambda p: p["topics"].pop())

    def test_벡터_자리에_글자를_넣으면_거절한다(self):
        text = "회사에서 한 일 ".encode() * 200
        padded = text + b" " * (-len(text) % (DIMENSION * 2))
        self.assert_rejected(
            lambda p: p["vectors"].update(
                interestWork=base64.b64encode(padded).decode()
            )
        )
        self.assert_rejected(lambda p: p["vectors"].update(interestWork="예시회사"))
        self.assert_rejected(lambda p: p["vectors"].update(interestWork=""))

    def test_분류기_자리에_글자를_넣으면_거절한다(self):
        for word in ("회사에서 한 일 ", "Built the payment system. "):
            for name in ("mean", "scale", "coefficients", "intercepts"):
                size = len(base64.b64decode(self.profile["classifier"][name]))
                text = (word.encode() * size)[:size]
                encoded = base64.b64encode(text).decode()
                with self.subTest(word=word, name=name):
                    self.assert_rejected(
                        lambda p, n=name, e=encoded: p["classifier"].update({n: e})
                    )

    def test_폭이_0인_분류기를_거절한다(self):
        zeros = base64.b64encode(bytes(DIMENSION * 2)).decode()
        self.assert_rejected(lambda p: p["classifier"].update(scale=zeros))

    def test_모르는_주제와_모델과_날짜를_거절한다(self):
        self.assert_rejected(lambda p: p["topics"][0].update(topic="예시회사"))
        self.assert_rejected(
            lambda p: p["topics"][1].update(topic=p["topics"][0]["topic"])
        )
        self.assert_rejected(lambda p: p["topics"][0].update(gap=1.5))
        self.assert_rejected(lambda p: p["topics"][0].update(gap=float("nan")))
        self.assert_rejected(lambda p: p.update(model="다른 모델"))
        self.assert_rejected(lambda p: p.update(model=MODEL_NAME))
        self.assert_rejected(lambda p: p.update(createdOn="어제"))


if __name__ == "__main__":
    unittest.main()
