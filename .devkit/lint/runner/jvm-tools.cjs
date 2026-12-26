"use strict";
/**
 * JVM 린터 캐시 — 판 표(jvm-tools.json)와 «받아 둔 도구 찾기»의 한 자리.
 *
 * 왜 lint/runner 아래: 실행기는 소비 레포에 `.devkit/lint/runner/` 사본으로 깔려 devkit 의 tools/ 를 못 부름.
 *   받기(tools/lint-jvm-fetch.js)와 실행(run.cjs·jvm.cjs)이 같은 표·같은 캐시 자리를 읽어야 판이 갈리지 않음(설계 10.1 «도구 설치»).
 * 캐시: <home>/.devkit/cache/jvm-lint/<도구>-<판>/ · 표식 .devkit-fetched 의 sha256 이 표와 같을 때만 «있음».
 * 네트워크·쓰기 없음(받기는 lint-jvm-fetch 몫).
 */
const fs = require("fs");
const os = require("os");
const path = require("path");
const { spawnSync } = require("child_process");

const DONE_MARK = ".devkit-fetched";
const TABLE = path.join(__dirname, "jvm-tools.json");

/** 판 표 — 못 읽으면 예외(빈 표로 이어가지 않음). @returns {Record<string, object>} */
function specs() {
  const all = JSON.parse(fs.readFileSync(TABLE, "utf8"));
  return Object.fromEntries(Object.entries(all).filter(([k]) => !k.startsWith("_")));
}

function specOf(name, o = {}) {
  const s = (o.specs || specs())[name];
  if (!s) throw new Error(`판 표에 없는 도구: ${name}`);
  return s;
}

const homeRoot = (o = {}) => o.home || process.env.DEVKIT_HOME || os.homedir();
const cacheRoot = (o = {}) => path.join(homeRoot(o), ".devkit", "cache", "jvm-lint");
const toolDir = (name, spec, o = {}) => path.join(cacheRoot(o), `${name}-${spec.version}`);

/** 받아 둔 도구 — 표식의 sha256 이 판 표와 같을 때만. @returns {{dir:string, spec:object}|null} */
function installed(name, o = {}) {
  const spec = specOf(name, o);
  const dir = toolDir(name, spec, o);
  let mark = null;
  try { mark = fs.readFileSync(path.join(dir, DONE_MARK), "utf8").trim(); } catch { return null; }
  return mark === spec.sha256 ? { dir, spec } : null;
}

/** 실행 명령 — 셸 스크립트 없이 java 로(윈도·맥·리눅스 같은 꼴) · 없으면 null. @returns {{cmd:string, args:string[]}|null} */
function launch(name, o = {}) {
  const got = installed(name, o);
  if (!got) return null;
  const run = got.spec.run;
  if (run.jar) return { cmd: "java", args: ["-jar", path.join(got.dir, run.jar)] };
  return { cmd: "java", args: ["-cp", run.classpath.map((c) => path.join(got.dir, c)).join(path.delimiter), run.main] };
}

/** `java -version` 출력 → 주 판(1.8 꼴은 8) · 못 읽으면 null. */
function parseJavaMajor(text) {
  const m = /version "(\d+)(?:\.(\d+))?/.exec(String(text || ""));
  if (!m) return null;
  return m[1] === "1" ? Number(m[2]) : Number(m[1]);
}

/** 이 기계 PATH 의 java 주 판 · java 없으면 null. */
function javaMajor() {
  const r = spawnSync("java", ["-version"], { encoding: "utf8" });
  return r.status === 0 ? parseJavaMajor(`${r.stderr}\n${r.stdout}`) : null;
}

module.exports = { DONE_MARK, specs, specOf, cacheRoot, toolDir, installed, launch, parseJavaMajor, javaMajor };
