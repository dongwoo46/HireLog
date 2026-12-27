import assert from "node:assert/strict";
import { test } from "node:test";
import {
  readProfileFile,
  uploadFailureMessage,
} from "../src/utils/careerProfile.ts";

const PROFILE = {
  kind: "hirelog-career-profile",
  version: 3,
  model: "m",
  createdOn: "2026-12-27",
  vectors: {},
  topics: [],
  classifier: {},
  skills: [],
};

const read = (content: unknown) =>
  readProfileFile({
    text: () =>
      Promise.resolve(
        typeof content === "string" ? content : JSON.stringify(content),
      ),
  });

test("서버가 거절한 이유가 있으면 그대로 보여준다", () => {
  assert.equal(
    uploadFailureMessage(400, "주제 목록이 맞지 않아요."),
    "주제 목록이 맞지 않아요.",
  );
  assert.equal(
    uploadFailureMessage(413, "커리어 파일이 6MB보다 커요."),
    "커리어 파일이 6MB보다 커요.",
  );
});

test("파일이 커서 막힌 것과 그 밖의 실패를 나눠 알린다", () => {
  assert.match(uploadFailureMessage(413), /파일이 커서/);
  assert.match(uploadFailureMessage(500, "Internal"), /잠시 뒤에 다시/);
  assert.match(uploadFailureMessage(undefined), /잠시 뒤에 다시/);
});

test("도구가 만든 파일만 보낼 값으로 돌려준다", async () => {
  assert.deepEqual(await read(PROFILE), { profile: PROFILE });
});

test("다른 파일은 보내지 않고 이유를 알린다", async () => {
  const missing: Partial<typeof PROFILE> = { ...PROFILE };
  delete missing.classifier;
  const others = [
    "이력서 본문",
    "[1]",
    "null",
    { kind: "a" },
    { ...PROFILE, kind: "a" },
    { ...PROFILE, resume: "이력서 본문" },
    missing,
  ];
  for (const other of others) {
    const result = await read(other);
    assert.ok("failure" in result);
    assert.match(result.failure, /커리어 파일이 아니에요/);
  }
});

test("파일을 읽지 못하면 다시 고르라고 알린다", async () => {
  const result = await readProfileFile({
    text: () => Promise.reject(new Error("NotReadableError")),
  });

  assert.ok("failure" in result);
  assert.match(result.failure, /다시 골라/);
});
