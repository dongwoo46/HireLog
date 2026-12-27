import assert from "node:assert/strict";
import { test } from "node:test";
import {
  parseProfileFile,
  uploadFailureMessage,
} from "../src/utils/careerProfile.ts";

test("서버가 거절한 이유가 있으면 그대로 보여준다", () => {
  assert.equal(
    uploadFailureMessage(400, "주제 목록이 맞지 않아요."),
    "주제 목록이 맞지 않아요.",
  );
});

test("파일이 커서 막힌 것과 그 밖의 실패를 나눠 알린다", () => {
  assert.match(uploadFailureMessage(413), /파일이 커서/);
  assert.match(uploadFailureMessage(500, "Internal"), /잠시 뒤에 다시/);
  assert.match(uploadFailureMessage(undefined), /잠시 뒤에 다시/);
});

test("JSON 이 아닌 파일은 올리지 않는다", () => {
  assert.equal(parseProfileFile("이력서 본문"), null);
  assert.equal(parseProfileFile("[1]"), null);
  assert.deepEqual(parseProfileFile('{"kind":"a"}'), { kind: "a" });
});
