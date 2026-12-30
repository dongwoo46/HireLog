"use strict";
/**
 * wired-copy — «이 파일이 devkit 원본을 그대로 옮긴 도장 사본인가» 의 판정 한 벌. 린트 실행기(run.cjs)와 API 오류 게이트(tools/vendored-copy.js)가 같이 씀.
 *
 * 왜: 게이트마다 사본을 알아보는 방법이 달라(실행기 = 폴더 이름 목록 · API 오류 게이트 = 도장) 배선 항목이 늘 때마다 설치 커밋이 막힘(#3840 · #3928 · #3929).
 * 판정: 도장 줄(1번째 줄 · 셔뱅이면 2번째 줄)을 뺀 나머지의 해시가 원본의 해시와 같음. 도장만 있거나 한 글자라도 고친 파일은 앱 코드로 검사받음.
 * 원본 해시를 얻는 길만 둘로 다름:
 *   API 오류 게이트 = 설치된 devkit 의 원본을 그 자리에서 읽음.
 *   실행기 = 소비 레포 CI 에는 devkit 이 없어, lint-sync 가 함께 쓰는 옆 파일 wired-copies.json 을 읽음(내용 = tools/wired-copies.js).
 * 목록 위조: 목록은 레포 파일이라 고칠 수 있음 · 실행기 자신도 같은 폴더의 레포 파일이라 새 우회로가 아님 · 둘 다 lint-sync check 가 손편집으로 잡음.
 * 목록이 없거나 못 읽으면 사본이 아닌 것으로 봄(검사함).
 * 시험: tests/wired-copies-gates.test.js · tests/vendored-copy.test.js
 */
const fs = require("fs");
const path = require("path");
const crypto = require("crypto");

const LIST_NAME = "wired-copies.json";
const EXCLUDED = "devkit-copy"; // 증거의 excluded 칸 — 린트를 안 돌린 까닭
const STAMP_RE = /^[ \t]*(?:\/\/|#)[ \t]*vendored from devkit v(\d+\.\d+\.\d+(?:[-+][0-9A-Za-z.-]+)?)[ \t]+([A-Za-z0-9._/-]+)(?:[ \t]+([\p{L}\p{M}\p{N}\p{P}\p{S} \t]*))?$/u;
const CODING_RE = /coding[:=]/i; // PEP 263 인코딩 선언 — 대조 대상 바이트의 해석이 바뀜

const lf = (s) => s.replace(/\r\n/g, "\n");

/**
 * 파일의 도장(순수).
 * @param {string} text @returns {{version:string, rel:string, line:number}|null} line = 도장 줄의 0부터 센 자리
 */
function parseStamp(text) {
  if (typeof text !== "string") return null;
  const lines = text.split("\n", 3);
  const at = (lines[0] || "").startsWith("#!") ? 1 : 0;
  const line = (lines[at] || "").replace(/\r$/, ""); // CRLF 의 줄 끝 CR 하나만
  const m = STAMP_RE.exec(line);
  if (!m) return null;
  const note = m[3] || "";
  if (/\\[ \t]*$/.test(note) || CODING_RE.test(note)) return null;
  return { version: m[1], rel: m[2], line: at };
}

/** 원본의 해시(순수) — 줄바꿈 꼴(CRLF)만 맞추고 그 밖의 글자는 전부 셈. */
const hashOf = (original) => crypto.createHash("sha256").update(lf(original), "utf8").digest("hex");

/** 도장 사본이 그 해시의 원본과 같은가(순수) — 도장 줄 하나만 빼고 대조. */
function matches(text, originalHash) {
  const stamp = parseStamp(text);
  if (!stamp || typeof originalHash !== "string") return false;
  const lines = text.split("\n");
  lines.splice(stamp.line, 1);
  const body = lines.join("\n");
  if (body.startsWith("#!") && stamp.line !== 1) return false; // 셔뱅 원본은 도장이 2번째 줄이어야 함
  return hashOf(body) === originalHash;
}

/** 실행기 옆 목록 → { 원본 경로: 해시 } · 없거나 깨지면 빈 목록(전부 검사). */
function readList(dir = __dirname) {
  try {
    const files = JSON.parse(fs.readFileSync(path.join(dir, LIST_NAME), "utf8")).files;
    return files && typeof files === "object" && !Array.isArray(files) ? files : {};
  } catch { return {}; } // 옛 동기화·깨진 목록 = 사본으로 안 봄(검사하는 쪽)
}

/** 목록에 있는 원본의 그대로 사본인가(순수). */
function isListed(text, files) {
  const stamp = parseStamp(text);
  return !!stamp && Object.hasOwn(files, stamp.rel) && matches(text, files[stamp.rel]);
}

module.exports = { LIST_NAME, EXCLUDED, STAMP_RE, parseStamp, hashOf, matches, readList, isListed };
