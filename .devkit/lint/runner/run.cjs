#!/usr/bin/env node
"use strict";
/**
 * devkit lint runner — 레포 커밋 훅이 부르는 실행기(`node .devkit/lint/runner/run.cjs`). lint-sync 가 레포로 복사.
 *
 * 왜: «이 레포에서 린터가 도나»는 설정 글자로 추정하면 거짓 초록(주석 속 경로 · ignore 무시 등 — lint-guide r1 리뷰 4종).
 *   판정은 실행 증거만(사람 결정 2026-10-16). 이 실행기가 스테이징된 내용을 레포에 깔린 린터로 돌리고,
 *   파일마다 «막는 등급으로 실제 켜진 규칙»을 남김 · 위반이면 exit 1 — 그 exit 가 차단 자리(사람 결정 2026-10-19).
 *   code-review 는 증명된 조항만 리뷰에서 뺌(lint-coverage) → 거짓 증명 = 조항이 말없이 빠짐(가장 나쁜 실패).
 *
 * 증거: `git rev-parse --git-path devkit/lint-evidence.json` (클론마다 · 커밋 안 됨 · worktree 별)
 *   { version: 1, at, files: { "<레포 상대경로>": { blob, lang, ran: [{ kind, rule, scope? }], passed, missing[], ignored? } } }
 *   kind = eslint | eslint-devkit | ruff | semgrep (lint-config.parseItem 과 같은 이름) | format(rule = ruff-format·prettier·ktlint·google-java-format ·
 *     prettier 는 config = repo|devkit · google-java-format 은 config = google|aosp) | static(rule = detekt·pmd · detekt 는 baseline = 기준선 씀 ·
 *     pmd 는 config = repo|devkit) · lang = js | python | kotlin | java
 *   scope = ESLint 만(common·rn·next·test·jest)
 *
 * 증명 규칙(늘 빠지는 쪽 — 증명이 빠지면 리뷰가 계속 볼 뿐):
 *   ESLint — 파일에서 가장 가까운 eslint.config.* 폴더 기준 해석 설정(calculateConfigForFile)에서 그 스코프의 error 규칙이 전부 error·옵션 같음.
 *   Ruff   — `--show-settings` 의 켜진 코드 · per-file-ignores 어디에든 나온 코드 제외 · 스테이징 내용 끝 카나리 줄(E703)이 지적돼야 «실제로 검사됨»
 *            (제외 설정이면 stdin 을 말없이 건너뛰고 «통과»처럼 보임 — 리뷰 r1 실측).
 *   semgrep — `paths.scanned` 에 든 파일만 · 규칙에 `paths:` 거르개가 있으면 파일별 적용을 몰라 증명 안 함.
 *            metadata `devkit-scope: changed-lines` 규칙은 이번 변경의 줄(커밋 = 스테이징 diff · 편집 = HEAD 대비)과 겹친 결과만 위반 ·
 *            증명엔 `lines: "changed"` · 바뀐 줄을 못 구하면 파일 전체(기존 코드 수백 곳이 커밋마다 막지 않게 — 사람 결정 2026-11-03).
 *   format — 파일 전체가 포매터 결과와 같나(ruff format --check · prettier.check) · 설정 = 레포 것, 없으면 devkit 기본(.devkit/lint/prettier/devkit.json) ·
 *            제외·무시 파일(ruff 카나리 · .prettierignore)·포맷 끈 파일(fmt: off·prettier-ignore)·pragma 로 건너뛴 파일은 증명 없음.
 *            .kt·.kts = ktlint · .java = google-java-format — 판·sha256 고정 캐시의 도구만(jvm.cjs · 없으면 missing).
 *   static — .kt·.kts = detekt(기준선 config/detekt/baseline.xml 의 지적은 안 막음) · .java = PMD(jvm-static.cjs) · 카나리·처리 오류로 건너뜀을 가름 ·
 *            .py = ruff C90·PL(py-static.cjs · config/ruff/static-baseline.json) · JS 계열 = eslint complexity·max-depth·max-lines-per-function(js-static.cjs · config/eslint/static-baseline.json) —
 *            파이썬·노드는 «기준선이 있는 프로젝트에서만» 판정 · 기준선은 위반 개수·크기까지 셈(static-baseline.cjs) · 커밋 훅은 기준선을 스테이징 내용으로 읽음.
 *   types — .py = pyrefly(기준선 config/pyrefly/baseline.json 의 오류는 안 막음 · 설정 파일 없으면 --preset default) · 제외 설정으로 건너뜀·끄는 주석·작업트리와 다른 파일은 증명 없음.
 *   공통 — 그 파일에서 인라인으로 끈 규칙(eslint-disable · noqa · nosemgrep)은 증명에서 뺌 · 실패한 실행은 증명 안 함.
 * 구조(kind arch · 커밋 훅만): `../arch/staged.cjs` 가 스테이징 diff 의 새 의존을 레포 구조 선언(rules/architecture.json)으로 판정 ·
 *   새 위반이면 exit 1 · 예외 주석·미판정·기존 위반 수는 증거의 `arch` 칸에 기록(설계 code-architecture-checks 계획 결정 7·9).
 *   사본이 없으면(옛 동기화) 판정 없음을 문구에 드러냄 — 실패로 막진 않음(lint-sync check 가 뒤처짐을 잡음).
 * 대상 아님: `.devkit/lint/**`(동기화한 규칙 시험 파일은 일부러 위반을 담음) · `lint/semgrep/*.py`(그 원본 — ESLint 만 까는 devkit CI 가 «CI 에 없음: ruff» 로 빨강, PR #3923) · `templates/` 아래 파이썬 계측 원본 둘(같은 까닭 · PR #3938) · devkit 원본 그대로의 배선 사본(폴더 이름이 아니라 내용으로 판정 · wired-copy.cjs · #3929) · 심볼릭 링크(스테이징 내용이 링크 문자열).
 * 린터 찾기: ESLint = 레포 node_modules(파일 쪽부터) · Ruff = $DEVKIT_LINT_RUFF → .venv/bin/ruff → PATH ·
 *   semgrep = $DEVKIT_LINT_SEMGREP → PATH · prettier = 레포 node_modules(파일 쪽부터 · 폴더별 한 번) ·
 *   ktlint·google-java-format = ~/.devkit/cache/jvm-lint(jvm-tools.cjs · 받기는 devkit tools/lint-jvm-fetch.js · 실행기는 안 받음).
 *   없으면 missing 에 이름(실패 아님 — 증명이 없을 뿐 · 출력에 드러냄). CI 모드는 실패(eslint-config 없음만 레포 선택이라 제외).
 * 모드: 인자 없음 = 커밋 훅(스테이징 내용 · 증거 기록) · --files = 편집 직후(작업트리) · --changed-since <ref> = CI(<ref>...HEAD 의 바뀐 파일 · `--with-arch` 를 더하면 PR 전 게이트용으로 구조 판정까지) ·
 *   --fix-format <경로>... = 판정과 같은 설정으로 고쳐 씀.
 *   --create-baseline <프로젝트 폴더> = 그 폴더 config/ktlint·config/detekt(Kotlin) · config/pyrefly·config/ruff(파이썬 · py-types.cjs·py-static.cjs) · config/eslint(노드 · js-static.cjs)에 기준선을 한 번 만듦(있으면 안 덮음).
 * exit: 0 = 대상 없음 또는 전부 통과 · 1 = 막는 위반 또는 린터 실행 오류 · 2 = git 레포 아님·사용법 오류
 */
const fs = require("fs");
const os = require("os");
const path = require("path");
const { spawnSync } = require("child_process");
// JVM 포맷은 .kt·.java 가 있을 때만 불러옴 — JS·Python 레포는 JVM 모듈 없이 돎(사본 하나만 둔 옛 꼴 포함)
const JVM_LANGS = new Set(["kotlin", "java"]);
const jvm = () => require("./jvm.cjs");

const JS_EXT = new Set([".js", ".jsx", ".ts", ".tsx", ".mjs", ".cjs", ".mts", ".cts"]);
const SCOPES = ["common", "rn", "next", "test", "jest"];
const FLAT_CONFIGS = ["eslint.config.js", "eslint.config.mjs", "eslint.config.cjs", "eslint.config.ts", "eslint.config.mts", "eslint.config.cts"];
// 옛 설정 폴더도 탐지 — «설정 없음»으로 숨김 금지 · 읽기 실패는 파일 단위 오류(리뷰 r2·r3)
const LEGACY_CONFIGS = [".eslintrc", ".eslintrc.js", ".eslintrc.cjs", ".eslintrc.json", ".eslintrc.yml", ".eslintrc.yaml"];
const CANARY = "__devkit_lint_canary__ = 1;";
const CANARY_CODE = "E703";

function langOf(rel) {
  const ext = path.extname(rel).toLowerCase();
  if (JS_EXT.has(ext)) return "js";
  if (ext === ".py") return "python";
  if (ext === ".kt" || ext === ".kts") return "kotlin";
  if (ext === ".java") return "java";
  return null;
}

/** 소비 레포에 까는 파이썬 계측의 devkit 원본 — 린트는 tests/wired-copies-gates.test.js(ruff 가 있을 때) · 소비 레포의 templates/ 파이썬은 그대로 대상 */
const DEVKIT_PY_ORIGINAL = /^templates\/(?:test-measure\/pytest|query-reuse-runtime\/sqlalchemy)\/devkit_[a-z_]+\.py$/;

/** 실행기 대상인가(경로만) — 린트 언어이고 lint-sync 사본(`.devkit/lint/`) 아래가 아님. 다른 배선 사본은 내용으로 뺌(splitWired). */
const isTarget = (rel) => !!langOf(rel) && !/^\.devkit\/lint\/|^lint\/semgrep\/[^/]+\.py$/.test(rel) && !DEVKIT_PY_ORIGINAL.test(rel);

// ── 해석된 설정·파일 읽기(순수) ────────────────────────────────────────────

/** `ruff check --show-settings <파일>` 출력 → { enabled, perFileIgnored } (코드 Set). */
function parseRuffSettings(text) {
  const enabled = new Set();
  const perFileIgnored = new Set();
  let block = null;
  for (const line of String(text).split("\n")) {
    if (/^linter\.rules\.enabled = \[/.test(line)) { block = "enabled"; continue; }
    if (/^linter\.per_file_ignores = \{/.test(line)) { block = "pfi"; continue; }
    if (block === "enabled" && /^\]/.test(line)) { block = null; continue; }
    if (block === "pfi" && /^\}/.test(line)) { block = null; continue; }
    const m = line.match(/\(([A-Z]+[0-9]+)\)/);
    if (!m) continue;
    if (block === "enabled") enabled.add(m[1]);
    else if (block === "pfi") perFileIgnored.add(m[1]);
  }
  return { enabled, perFileIgnored };
}

/** devkit 코드 중 증명된 것 — 켜졌고 어느 per-file-ignore 에도 안 나온 것. */
function ruffRan(settings, devkitCodes) {
  return devkitCodes.filter((c) => settings.enabled.has(c) && !settings.perFileIgnored.has(c)).map((rule) => ({ kind: "ruff", rule }));
}

/** devkit.toml 의 따옴표 코드(주석 줄 제외). */
function devkitRuffCodes(toml) {
  return [...String(toml).matchAll(/^\s*"([A-Z]+[0-9]+)"/gm)].map((m) => m[1]);
}

const severityOf = (v) => { const s = Array.isArray(v) ? v[0] : v; return s === 2 || s === "error" ? 2 : s === 1 || s === "warn" ? 1 : 0; };
const optionsOf = (v) => (Array.isArray(v) ? v.slice(1) : []);
const stable = (v) => (Array.isArray(v) ? `[${v.map(stable).join(",")}]` : v && typeof v === "object" ? `{${Object.keys(v).sort().map((k) => `${JSON.stringify(k)}:${stable(v[k])}`).join(",")}}` : JSON.stringify(v));

// 금지 목록형 규칙 — 항목이 더 많으면 더 엄격(스코프 파일이 common 항목을 합쳐 품음 · lint-config 의 합치기 대상과 같아야 · 시험이 고정).
//   허용 목록형(ignore·allow)은 거꾸로라 이 셋 밖은 완전히 같아야 증명.
const LIST_MERGED_RULES = new Set(["no-restricted-syntax", "no-restricted-properties", "no-restricted-imports"]);
const has = (list, x) => list.some((y) => stable(y) === stable(x));

/**
 * 해석 설정 옵션이 devkit 옵션을 덮나 — 목록형은 «devkit 항목을 모두 포함», 그 밖은 완전히 같음.
 * 포함은 항목이 서로 독립인 꼴에서만(리뷰 r2 · ESLint 9.39.4 실측): 문자열 patterns 는 한 gitignore 묶음이라 «!x» 로 풀리고,
 * properties 의 object 만·property 만 항목은 다른 항목에 가려짐 → 완전 일치만. 같은 이름 paths 항목이 둘 이상이면 ESLint 는 따로 지적하지만(실측)
 * 판정을 단순히 두려고 보수적으로 증명하지 않음(더 엄격한 레포 설정이 증명을 못 받을 뿐 — 거짓 증명은 없음).
 */
function optionsCover(rule, got, want) {
  const exact = () => stable(got) === stable(want);
  if (!LIST_MERGED_RULES.has(rule)) return exact();
  if (rule === "no-restricted-imports") {
    const g = got[0], w = want[0];
    if (!isObj(g) || !isObj(w) || got.length !== 1 || want.length !== 1) return exact();
    const keys = new Set([...Object.keys(g), ...Object.keys(w)]);
    return [...keys].every((k) => {
      const gl = g[k] || [], wl = w[k] || [];
      if (k === "paths") return Array.isArray(gl) && wl.every((x) => has(gl, x) && gl.filter((y) => pathName(y) === pathName(x)).length === 1);
      if (k === "patterns") {
        if (!Array.isArray(gl) || !wl.length) return true; // devkit patterns 가 비면 레포 patterns 는 paths 를 못 풂(묶음이 따로)
        if ([...gl, ...wl].some((x) => typeof x === "string")) return stable(gl) === stable(wl);
        return wl.every((x) => has(gl, x));
      }
      return stable(g[k]) === stable(w[k]);
    });
  }
  if (rule === "no-restricted-properties") {
    const pair = (x) => isObj(x) && typeof x.object === "string" && typeof x.property === "string" && !x.allowObjects && !x.allowProperties;
    if (![...got, ...want].every(pair)) return exact();
  }
  return want.every((x) => has(got, x));
}
const isObj = (v) => !!v && typeof v === "object" && !Array.isArray(v);
const pathName = (x) => (typeof x === "string" ? x : isObj(x) ? x.name : undefined); // paths 항목은 "x" 또는 { name: "x" }

/**
 * ESLint 해석 설정(rules) × devkit 스코프 파일들 → 증명된 규칙. 한 스코프는 그 스코프의 error 규칙이 전부
 * 해석 설정에서 error 이고 옵션이 devkit 옵션을 덮을 때만 증명(optionsCover — 대개 완전 일치 · 금지 목록형만 포함 · 옵션으로 약화 방지 · 리뷰 r1).
 */
function eslintRan(resolved, scopes, expected) {
  const out = [];
  for (const scope of SCOPES) {
    const rules = scopes[scope] && scopes[scope].rules;
    if (!rules) continue;
    const errors = Object.entries(rules).filter(([, v]) => severityOf(v) === 2);
    if (!errors.length) continue;
    // expected = devkit 값을 같은 ESLint 로 해석한 것(기본 옵션 합침 — 실제 ESLint 9 실측 · 리뷰 r2) · null = 해석 못 함 → 증명 안 함
    if (expected && expected[scope] === null) continue;
    const want = (name, v) => (expected && expected[scope] ? expected[scope][name] : v);
    const proven = errors.every(([name, v]) => resolved && Object.hasOwn(resolved, name) && severityOf(resolved[name]) === 2
      && want(name, v) !== undefined && optionsCover(name, optionsOf(resolved[name]), optionsOf(want(name, v))));
    if (!proven) continue;
    for (const [rule] of errors) out.push({ kind: rule.startsWith("devkit/") ? "eslint-devkit" : "eslint", rule, scope });
  }
  return out;
}

/** semgrep 규칙 파일 → [{ id, python, hasPaths, changedLines }]. changedLines = metadata `devkit-scope: changed-lines`(바뀐 줄의 결과만 남김). */
function semgrepRules(yml) {
  return String(yml).split(/^\s*-\s+id:\s*/m).slice(1).map((chunk) => {
    const id = chunk.split("\n")[0].trim();
    const langs = (chunk.match(/languages:\s*(\[[^\]]*\]|(?:\n\s*-\s*\S+)+)/) || [""])[0];
    return { id, python: /\bpython\b/.test(langs), hasPaths: /^\s*paths:\s*$/m.test(chunk), changedLines: /^\s*devkit-scope:\s*["']?changed-lines["']?\s*$/m.test(chunk) };
  });
}

/** git 의 C 따옴표 경로를 풂(순수) — `"a\"b\303\251"` → `a"bé`(8진수 바이트는 UTF-8). 따옴표 없으면 그대로. */
function unquoteGitPath(p) {
  const t = String(p);
  if (!t.startsWith('"') || !t.endsWith('"') || t.length < 2) return t;
  const bytes = [];
  const body = t.slice(1, -1);
  const ESC = { n: 10, t: 9, r: 13, a: 7, b: 8, f: 12, v: 11, "\\": 92, '"': 34 };
  for (let i = 0; i < body.length; i++) {
    const ch = body[i];
    if (ch !== "\\") { bytes.push(...Buffer.from(ch, "utf8")); continue; }
    const n = body[i + 1];
    if (/[0-7]/.test(n || "")) { bytes.push(parseInt(body.slice(i + 1, i + 4), 8)); i += 3; continue; }
    bytes.push(ESC[n] !== undefined ? ESC[n] : n.charCodeAt(0)); i += 1;
  }
  return Buffer.from(bytes).toString("utf8");
}

/** `+++ b/x` · `rename to x` 의 경로(순수) — 공백 든 경로에 git 이 붙이는 끝 TAB 을 떼고 따옴표를 풂 · `/dev/null` = null. */
function headerPath(raw, prefix) {
  const t = unquoteGitPath(String(raw).replace(/\t$/, ""));
  if (t === "/dev/null") return null;
  return prefix ? (t.startsWith(prefix) ? t.slice(prefix.length) : null) : t;
}

/**
 * `git diff -U0` 출력 → Map<경로, Set<줄>> — 새 쪽(+)에서 바뀐 줄. 지운 것만인 덩어리는 줄 없음 · 지운 파일은 안 넣음 ·
 * 이름만 바꾼 파일(rename to/copy to, 덩어리 없음)은 빈 집합. 머리 접두는 부르는 쪽이 a/·b/ 로 고정(diff.noprefix 설정 무관).
 * 덩어리 안 줄은 @@ 의 줄 수만큼 건너뜀 — 내용이 «++ …» 인 추가 줄(«+++ …»)을 파일 머리로 오인하지 않게(리뷰 R1-10a).
 */
/**
 * `diff --git a/P b/P` 머리의 경로 — 양쪽이 같은 경로일 때만(공백 든 경로도 길이로 가름) · 따옴표 경로·이름 바꾸기는 null(그 갈래는 rename to·+++ 가 맡음).
 * @param {string} rest «diff --git » 뒤 글 @returns {string|null}
 */
function samePathOf(rest) {
  if (!rest.startsWith("a/") || (rest.length - 5) % 2) return null;
  const n = (rest.length - 5) / 2;
  const a = rest.slice(2, 2 + n);
  return rest.slice(2 + n, 5 + n) === " b/" && rest.slice(5 + n) === a ? a : null;
}

function changedLineMap(diffText) {
  const map = new Map();
  let cur = null;
  let header = null;
  let oldLeft = 0, newLeft = 0;
  for (const line of String(diffText).split("\n")) {
    if (oldLeft > 0 || newLeft > 0) {
      if (line.startsWith("+")) newLeft--;
      else if (line.startsWith("-")) oldLeft--;
      else if (line.startsWith(" ")) { oldLeft--; newLeft--; }
      continue; // «\ No newline at end of file» 는 덩어리 끝 뒤라 여기 안 옴
    }
    if (line.startsWith("diff --git ")) { cur = null; header = samePathOf(line.slice(11)); continue; }
    // 모드만 바뀐 파일(덩어리·+++ 없음)은 «바뀐 줄 0»이 확실 — 등록 안 하면 null(파일 전체)로 떨어져 기존 줄까지 판정(리뷰 C-02)
    if (line.startsWith("new mode ")) { if (header && !map.has(header)) map.set(header, new Set()); continue; }
    let m = line.match(/^(?:rename|copy) to (.+)$/);
    if (m) { cur = headerPath(m[1], ""); if (cur && !map.has(cur)) map.set(cur, new Set()); continue; }
    if (line.startsWith("+++ ")) {
      cur = headerPath(line.slice(4), "b/"); // /dev/null = 지운 파일
      if (cur && !map.has(cur)) map.set(cur, new Set());
      continue;
    }
    m = line.match(/^@@ -\d+(?:,(\d+))? \+(\d+)(?:,(\d+))? @@/);
    if (m) {
      oldLeft = m[1] === undefined ? 1 : Number(m[1]);
      const start = Number(m[2]);
      newLeft = m[3] === undefined ? 1 : Number(m[3]);
      if (cur) for (let i = 0; i < newLeft; i++) map.get(cur).add(start + i);
    }
  }
  return map;
}

const splitRules = (s) => String(s || "").split(/[,\s]+/).map((x) => x.trim()).filter(Boolean);

/**
 * 파일에서 인라인으로 끈 규칙 — { all, rules }. 규칙을 안 적은 끄기는 all(어느 규칙인지 모름).
 * js: eslint-disable · eslint-disable-line · eslint-disable-next-line · python: `# noqa[: …]` · `# ruff: noqa[: …]` · `nosemgrep[: …]`.
 */
function suppressions(text, lang) {
  const t = String(text);
  const rules = [];
  let all = false;
  if (lang === "js") {
    for (const m of t.matchAll(/eslint-disable(?:-next-line|-line)?(?=[\s*]|$)([^\n*]*)/g)) {
      const listed = splitRules(m[1].replace(/--.*$/, ""));
      if (listed.length) rules.push(...listed); else all = true;
    }
  } else if (lang === "python") {
    for (const m of t.matchAll(/#\s*(?:ruff:\s*)?noqa\b(?::\s*([A-Z0-9][A-Z0-9,\s]*))?/gi)) {
      const listed = splitRules(m[1]);
      if (listed.length) rules.push(...listed.map((c) => c.toUpperCase())); else all = true;
    }
    for (const m of t.matchAll(/nosemgrep\b(?::\s*([\w.\-,\s]+))?/g)) {
      const listed = splitRules(m[1]);
      if (listed.length) rules.push(...listed); else rules.push("*semgrep*");
    }
  }
  return { all, rules: [...new Set(rules)] };
}

/** 끈 규칙을 증명에서 뺌 — all 은 kinds 에 든 종류만(ruff 의 noqa 가 semgrep 을 끄지 않음). semgrep 의 규칙 없는 nosemgrep = semgrep 전부. */
function dropSuppressed(ran, sup, kinds) {
  return ran.filter((r) => {
    if (!kinds.includes(r.kind)) return true;
    if (sup.all) return false;
    if (r.kind === "semgrep" && sup.rules.includes("*semgrep*")) return false;
    return !sup.rules.includes(r.rule);
  });
}

// ── 실행 ────────────────────────────────────────────────────────────────

const git = (root, args) => {
  const r = spawnSync("git", args, { cwd: root, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
  if (r.status !== 0) throw new Error(`git ${args.join(" ")}: ${String(r.stderr).trim()}`);
  return r.stdout;
};

// --text --no-textconv: `-diff`·binary 속성·NUL 바이트 파일도 줄 단위로, textconv 변환 글이 아닌 원문 줄 번호로(리뷰 R1-5)
const DIFF_ARGS = ["-c", "core.quotePath=false", "diff", "--no-color", "--no-ext-diff", "--text", "--no-textconv", "-U0", "-M", "--src-prefix=a/", "--dst-prefix=b/"];

/**
 * 파일별 바뀐 줄 — 커밋 = 스테이징 diff · 편집 = HEAD 대비 작업트리. 값 null = 못 구함 → 파일 전체(결과를 버리는 쪽으로 빠지지 않음).
 * 경로를 좁히지 않고 전체 diff 를 읽음 — 경로를 주면 원본이 빠져 이름 바꾸기를 못 잡음(리뷰 R1-2).
 * 빈 집합(바뀐 줄 없음)은 «diff 에 없음이 확실할 때»만: 편집 검사에서 추적 중이고 `--name-only` 에도 없는 파일.
 * `--name-only` 에 있는데 패치에서 못 찾은 파일(경로 해석 실패 등)은 null(리뷰 R1-1).
 */
function changedLinesFor(root, rels, editMode, since) {
  const out = Object.fromEntries(rels.map((r) => [r, null]));
  const range = since ? [`${since}...HEAD`] : editMode ? ["HEAD"] : ["--cached"]; // since = CI(PR 범위)
  let map, named;
  try {
    // 이름 상태를 먼저(텍스트 diff 없음 · 가벼움) → 대상 파일과 그 이름 바꾸기 원본만으로 패치를 좁힘.
    //   전체 패치를 --text 로 돌리면 편집마다 레포의 무관한 바이너리까지 글자로 diff(2회차 리뷰 N1 · 출력 상한·시간 제한 초과 위험)
    const want = new Set(rels);
    const status = git(root, [...DIFF_ARGS, "--name-status", "-z", ...range]).split("\0");
    named = new Set();
    const paths = new Set(rels);
    for (let i = 0; i < status.length && status[i]; ) {
      const code = status[i];
      if (/^[RC]/.test(code)) { const from = status[i + 1], to = status[i + 2]; if (want.has(to)) { named.add(to); paths.add(from); } i += 3; }
      else { if (want.has(status[i + 1])) named.add(status[i + 1]); i += 2; }
    }
    map = changedLineMap(git(root, [...DIFF_ARGS, ...range, "--", ...[...paths].map((p) => `:(literal)${p}`)]));
  } catch { return out; } // HEAD 없음 등
  let tracked = new Set();
  if (editMode && !since) { try { tracked = new Set(git(root, ["ls-files", "-z", "--", ...rels]).split("\0").filter(Boolean)); } catch { tracked = new Set(); } }
  for (const r of rels) {
    if (map.has(r)) out[r] = map.get(r);
    else if (named.has(r)) out[r] = null;
    else out[r] = editMode && tracked.has(r) ? new Set() : null;
  }
  return out;
}

/**
 * `git diff --raw -z`·`git diff-tree --raw -z` → 더하거나 바뀐 경로(새 쪽) — 새 모드가 심볼릭 링크(120000)면 제외(QA D6: 스테이징 내용이
 * 링크 문자열이라 그 글을 린트·포맷하면 거짓 막힘·거짓 증명 · 링크 대상이 레포 파일이면 그 파일이 따로 판정됨).
 * 이름 바꾸기·복사(R·C)는 경로 둘(원본·새) — 새 쪽만. 부르는 쪽 필터는 CHANGED_FILTER(T 포함).
 */
function rawPaths(out) {
  const t = String(out || "").split("\0");
  const paths = [];
  for (let i = 0; i < t.length; i++) {
    if (!t[i].startsWith(":")) continue;
    const meta = t[i].slice(1).split(" ");
    const two = /^[RC]/.test(meta[4] || "");
    const p = two ? t[i + 2] : t[i + 1];
    i += two ? 2 : 1;
    if (p && meta[1] !== "120000") paths.push(p);
  }
  return paths;
}

/**
 * 검사할 변경 종류 — 더함·복사·수정·이름 바꿈·종류 바뀜(T). T(링크 → 일반 파일)를 빼면 그 파일이 커밋 훅·CI 둘 다 검사 밖(리뷰 F-05) ·
 * 일반 파일 → 링크 T 는 rawPaths 가 새 모드로 뺌. lint-evidence 도 이 값을 씀(판정·증거 대조가 같은 목록).
 */
const CHANGED_FILTER = "--diff-filter=ACMRT";

function stagedFiles(root) {
  return rawPaths(git(root, ["-c", "core.quotePath=false", "diff", "--cached", "--raw", "--no-abbrev", CHANGED_FILTER, "-z"]));
}

function findBin(root, envName, candidates) {
  for (const c of [process.env[envName], ...candidates].filter(Boolean)) {
    const r = spawnSync(c, ["--version"], { cwd: root, encoding: "utf8" });
    if (!r.error && r.status === 0) return c;
  }
  return null;
}

function readJson(p) { try { return JSON.parse(fs.readFileSync(p, "utf8")); } catch { return null; } }

/** 파일에서 위로 올라가며 가장 가까운 flat config 폴더(레포 루트까지) · 없으면 null. */
function configDirOf(root, abs) {
  for (let d = path.dirname(abs); ; d = path.dirname(d)) {
    if ([...FLAT_CONFIGS, ...LEGACY_CONFIGS].some((n) => fs.existsSync(path.join(d, n)))) return d;
    if (d === root || path.dirname(d) === d || !d.startsWith(root)) return null;
  }
}

/**
 * 설정 폴더의 방식대로 ESLint 클래스를 불러옴 — flat 이 없고 옛 .eslintrc 만 있으면 옛 방식(ESLint 9 의 기본 flat 클래스는 옛 설정을 못 읽음 · 리뷰 r3).
 * @returns {Promise<{ESLint:Function, flat:boolean}|{absent:true}|{error:string}>} absent = 레포에 eslint 가 없음
 */
async function loadESLint(root, dir) {
  let mod = null;
  try { mod = require(require.resolve("eslint", { paths: [dir, root] })); } catch { mod = null; }
  if (!mod || !mod.ESLint) return { absent: true };
  const flat = FLAT_CONFIGS.some((n) => fs.existsSync(path.join(dir, n)));
  try { return { ESLint: typeof mod.loadESLint === "function" ? await mod.loadESLint({ useFlatConfig: flat }) : mod.ESLint, flat }; }
  catch (err) { return { error: String((err && err.message) || err).split("\n")[0] }; }
}

/** ESLint 가 못 돈 까닭 한 줄 — 패키지를 못 찾은 오류는 설치 안내로(판정 모듈이 없는 옛 사본은 종전 문구 · 어느 쪽이든 막음). */
function eslintFailure(root, dir, what, err) {
  const D = loadOptional("./deps-ready.cjs");
  return (D && D.missingDepsLine(root, dir, err)) || `${what}: ${String((err && err.message) || err).split("\n")[0]}`;
}

async function lintJs(root, files, entries, proof = true) {
  const scopes = Object.fromEntries(SCOPES.map((s) => [s, readJson(path.join(root, ".devkit", "lint", "eslint", `${s}.json`))]).filter(([, v]) => v));
  const byDir = new Map();
  for (const f of files) {
    const abs = path.join(root, f.rel);
    const dir = configDirOf(root, abs);
    if (!dir) { entries[f.rel].missing.push("eslint-config"); continue; }
    if (!byDir.has(dir)) byDir.set(dir, []);
    byDir.get(dir).push(f);
  }
  for (const [dir, group] of byDir) {
    const loaded = await loadESLint(root, dir);
    if (loaded.absent) { for (const f of group) entries[f.rel].missing.push("eslint"); continue; }
    if (loaded.error) { for (const f of group) { entries[f.rel].passed = false; entries[f.rel].error = eslintFailure(root, dir, "eslint 불러오기 실패", loaded.error); } continue; }
    const { ESLint, flat } = loaded;
    const eslint = new ESLint({ cwd: dir });
    let strict = null; // 끄는 주석 무시 실행 — 폴더별 한 번(리뷰 r3 nit)
    const expectedBy = new Map(); // devkit 값 정규화 — «폴더 + 그 파일에 걸린 plugins 이름 묶음»별 한 번(파일마다 plugins 가 다를 수 있음 · 리뷰 r4) · 옛 방식은 정규화 안 함 = 증명 없음
    for (const f of group) {
      const e = entries[f.rel];
      const abs = path.join(root, f.rel);
      let cfg;
      try {
        if (await eslint.isPathIgnored(abs)) { e.ignored = true; continue; }
        cfg = await eslint.calculateConfigForFile(abs);
        e.hexIgnore = hexIgnoreOf(cfg, dir);
      } catch (err) { e.passed = false; e.error = eslintFailure(root, dir, "eslint 설정 읽기 실패", err); continue; }
      const [res] = await eslint.lintText(f.text, { filePath: abs });
      if (res && res.errorCount > 0) {
        e.passed = false;
        for (const m of res.messages || []) if (m.severity === 2) e.violations.push({ tool: "eslint", rule: m.ruleId || null, line: m.line || null, endLine: m.endLine || undefined, message: m.message || "" });
        continue;
      }
      if (!proof) continue; // 편집 검사 — 증명(ran)은 버리니 계산 안 함(리뷰 #1717 F7)
      const pkey = Object.keys((cfg && cfg.plugins) || {}).sort().join(",");
      if (!expectedBy.has(pkey)) expectedBy.set(pkey, flat ? await normalizedScopes(ESLint, dir, abs, cfg, scopes) : Object.fromEntries(SCOPES.map((s) => [s, null])));
      const expected = expectedBy.get(pkey);
      const sup = suppressions(f.text, "js");
      for (const m of (res && res.suppressedMessages) || []) if (m.ruleId) sup.rules.push(m.ruleId);
      // 끄는 주석을 무시한 엄격 실행 — 거기서만 나온 위반 규칙은 주석으로 꺼진 것(형태 무관: 끄기·인라인 설정 주석 · 리뷰 r2)
      if (/eslint/.test(f.text)) {
        if (!strict) strict = new ESLint({ cwd: dir, allowInlineConfig: false });
        const [s] = await strict.lintText(f.text, { filePath: abs });
        for (const m of (s && s.messages) || []) if (m.ruleId && m.severity === 2) sup.rules.push(m.ruleId);
      }
      e.ran.push(...dropSuppressed(eslintRan(cfg && cfg.rules, scopes, expected), sup, ["eslint", "eslint-devkit"]));
    }
  }
}

// 덮어쓰기 설정이 모든 JS 계열 파일에 걸리게 — `files` 가 없거나 `**/*`(전체 꼴)면 ESLint 9 는 .js 계열에만 적용(리뷰 r3 실측)
const OVERRIDE_FILES = [...JS_EXT].map((x) => `**/*${x}`);

/** devkit 스코프 파일의 error 규칙을 같은 ESLint 로 해석 — { scope: rules | null(해석 실패 → 증명 안 함) }. 결과는 규칙·plugins 에만 달려 폴더별 한 번. */
async function normalizedScopes(ESLint, dir, abs, cfg, scopes) {
  const out = {};
  for (const scope of SCOPES) {
    const rules = scopes[scope] && scopes[scope].rules;
    if (!rules) continue;
    const errorRules = Object.fromEntries(Object.entries(rules).filter(([, v]) => severityOf(v) === 2));
    if (!Object.keys(errorRules).length) continue;
    try {
      const n = new ESLint({ cwd: dir, overrideConfigFile: true, overrideConfig: [{ files: OVERRIDE_FILES, plugins: (cfg && cfg.plugins) || {}, rules: errorRules }] });
      out[scope] = ((await n.calculateConfigForFile(abs)) || {}).rules || null;
    } catch { out[scope] = null; }
  }
  return out;
}

/** ruff 실행 파일 — 린트·포맷이 같은 것을 씀(한 번만 찾음 · 리뷰 C-10). */
const findRuff = (root) => findBin(root, "DEVKIT_LINT_RUFF", [path.join(root, ".venv", "bin", "ruff"), "ruff"]);
/** pyrefly 실행 파일(타입 검사) — $DEVKIT_LINT_PYREFLY → .venv/bin/pyrefly → PATH. */
const findPyrefly = (root) => findBin(root, "DEVKIT_LINT_PYREFLY", [path.join(root, ".venv", "bin", "pyrefly"), "pyrefly"]);

function lintRuff(root, files, entries, proof = true, ruff = findRuff(root)) {
  if (!ruff) { for (const f of files) entries[f.rel].missing.push("ruff"); return; }
  const tomlPath = path.join(root, ".devkit/lint/ruff/devkit.toml");
  const codes = devkitRuffCodes(fs.existsSync(tomlPath) ? fs.readFileSync(tomlPath, "utf8") : "");
  for (const f of files) {
    const e = entries[f.rel];
    const abs = path.join(root, f.rel);
    const run = spawnSync(ruff, ["check", "--no-fix", "--force-exclude", "--output-format", "json", "--stdin-filename", abs, "-"], { cwd: root, input: f.text, encoding: "utf8" });
    if (run.status !== 0) { // 1 = 위반 · 그 밖 = 실행 오류(조용한 통과 금지)
      e.passed = false;
      if (run.status !== 1) { e.error = `ruff exit ${run.status}`; continue; }
      for (const x of readJsonText(run.stdout) || []) if (x) e.violations.push({ tool: "ruff", rule: x.code || "syntax-error", line: (x.location && x.location.row) || null, endLine: (x.end_location && x.end_location.row) || undefined, message: x.message || "" }); // 코드 없음 = 구문 오류(리뷰 #1717 F3)
      continue;
    }
    if (!proof) continue; // 편집 검사 — 카나리·설정 해석·끄는 주석 판정은 증명용(리뷰 #1717 F7)
    const canary = spawnSync(ruff, ["check", "--no-fix", "--force-exclude", "--extend-select", CANARY_CODE, "--output-format", "json", "--stdin-filename", abs, "-"],
      { cwd: root, input: `${f.text.replace(/\n?$/, "\n")}${CANARY}\n`, encoding: "utf8" });
    const seen = readJsonText(canary.stdout);
    if (!Array.isArray(seen) || !seen.some((x) => x && x.code === CANARY_CODE)) continue; // 실제로 검사되지 않음(제외 설정 등) — 증명 없음
    const settings = spawnSync(ruff, ["check", "--show-settings", abs], { cwd: root, encoding: "utf8" });
    if (settings.status !== 0) continue;
    const sup = suppressions(f.text, "python");
    if (/noqa|ruff:/i.test(f.text)) { // 끄는 주석 무시(`--ignore-noqa` — 줄·파일·flake8·범위 끄기 전부) 실행에서만 나온 코드 = 꺼진 것
      const strict = readJsonText(spawnSync(ruff, ["check", "--no-fix", "--force-exclude", "--ignore-noqa", "--output-format", "json", "--stdin-filename", abs, "-"], { cwd: root, input: f.text, encoding: "utf8" }).stdout);
      if (!Array.isArray(strict)) continue; // 판정 못 함 — 증명 없음
      for (const x of strict) if (x && x.code) sup.rules.push(x.code);
    }
    e.ran.push(...dropSuppressed(ruffRan(parseRuffSettings(settings.stdout), codes), sup, ["ruff"]));
  }
}

/** @param {boolean} [wholeFile] 기준 커밋 내용 판정 — 지금 diff 의 줄 번호가 안 맞으므로 바뀐 줄 거르기를 끔 */
function lintSemgrep(root, files, entries, proof = true, editMode = false, since = null, wholeFile = false) {
  const dir = path.join(root, ".devkit", "lint", "semgrep");
  let rules = [];
  try { rules = fs.readdirSync(dir).filter((n) => /\.ya?ml$/.test(n)).flatMap((n) => semgrepRules(fs.readFileSync(path.join(dir, n), "utf8"))).filter((r) => r.python); } catch { rules = []; }
  if (!rules.length) return;
  const semgrep = findBin(root, "DEVKIT_LINT_SEMGREP", ["semgrep"]);
  if (!semgrep) { for (const f of files) entries[f.rel].missing.push("semgrep"); return; }
  const tmp = fs.realpathSync(fs.mkdtempSync(path.join(os.tmpdir(), "devkit-lint-")));
  try {
    for (const f of files) { const p = path.join(tmp, f.rel); fs.mkdirSync(path.dirname(p), { recursive: true }); fs.writeFileSync(p, f.text); }
    const run = spawnSync(semgrep, ["scan", "--config", dir, "--error", "--metrics=off", "--json", "--quiet", "."], { cwd: tmp, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
    const out = readJsonText(run.stdout);
    const rel = (p) => path.relative(tmp, path.resolve(tmp, p)).split(path.sep).join("/");
    const scanned = new Set(((out && out.paths && out.paths.scanned) || []).map(rel));
    // 바뀐 줄 규칙의 결과는 이번 변경의 줄과 겹칠 때만(사람 결정 2026-11-03) · 바뀐 줄을 못 구한 파일은 전부 남김
    const scoped = new Set(rules.filter((r) => r.changedLines && !wholeFile).map((r) => r.id));
    const changed = scoped.size ? changedLinesFor(root, files.map((f) => f.rel), editMode, since) : {};
    const ruleOf = (r) => String(r.check_id || "").split(".").pop();
    const keep = (r) => {
      if (!scoped.has(ruleOf(r))) return true;
      const lines = changed[rel(r.path)];
      if (!lines) return true;
      const a = (r.start && r.start.line) || 0, b = (r.end && r.end.line) || a;
      for (let i = a; i <= b; i++) if (lines.has(i)) return true;
      return false;
    };
    const results = ((out && out.results) || []).filter(keep);
    const failed = new Set(results.map((r) => rel(r.path)));
    const hitsOf = (k) => results.filter((r) => rel(r.path) === k)
      .map((r) => ({ tool: "semgrep", rule: String(r.check_id || "").split(".").pop() || null, line: (r.start && r.start.line) || null, endLine: (r.end && r.end.line) || undefined, message: (r.extra && r.extra.message) || "" }));
    // semgrep 오류(구문 오류·시간 초과 등)가 난 파일은 그 규칙이 다 돌았다고 볼 수 없음 · 경로 없는 오류 = 전부(리뷰 r2)
    const errs = (out && Array.isArray(out.errors) && out.errors) || [];
    const errAll = errs.some((x) => !x || !x.path);
    const errFiles = new Set(errs.filter((x) => x && x.path).map((x) => rel(x.path)));
    // nosem 무시 실행 — 거기서만 나온 규칙은 nosem 으로 꺼진 것(파일별)
    const nosem = new Map();
    if (proof && files.some((f) => /nosem/.test(f.text))) {
      const s = readJsonText(spawnSync(semgrep, ["scan", "--config", dir, "--disable-nosem", "--metrics=off", "--json", "--quiet", "."], { cwd: tmp, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 }).stdout);
      for (const r of (s && s.results) || []) { const k = rel(r.path); if (!nosem.has(k)) nosem.set(k, []); nosem.get(k).push(String(r.check_id || "").split(".").pop()); }
      if (!s) for (const f of files) nosem.set(f.rel, ["*semgrep*"]);
    }
    for (const f of files) {
      const e = entries[f.rel];
      if ((run.status !== 0 && run.status !== 1) || !out) { e.passed = false; e.error = `semgrep exit ${run.status}`; continue; } // 실행 오류 — 통과 아님
      if (failed.has(f.rel)) { e.passed = false; e.violations.push(...hitsOf(f.rel)); continue; }
      if (!proof || !scanned.has(f.rel) || errAll || errFiles.has(f.rel)) continue; // 안 훑음·오류 — 증명 없음
      const proven = rules.filter((r) => !r.hasPaths).map((r) => ({ kind: "semgrep", rule: r.id, ...(r.changedLines ? { lines: "changed" } : {}) }));
      const sup = suppressions(f.text, "python");
      sup.rules.push(...(nosem.get(f.rel) || []));
      e.ran.push(...dropSuppressed(proven, sup, ["semgrep"]));
    }
  } finally { fs.rmSync(tmp, { recursive: true, force: true }); }
}
function readJsonText(t) { try { return JSON.parse(t); } catch { return null; } }

// ── 포맷(kind format) ─────────────────────────────────────────────────────
// 판정 단위 = 커밋에 든 파일 전체가 포맷 기준에 맞나(사람 결정 2026-11-15 · docs/features/running/format-static-checks).
// 설정 = 레포 것이 있으면 레포, 없으면 devkit 기본(ruff = ruff 기본값 · prettier = .devkit/lint/prettier/devkit.json).
// 위반 메시지에 고칠 명령을 실음 — 고치기는 이 실행기의 --fix-format(판정과 같은 설정 · 리뷰 C-02: CLI 는 --config 를 주면
//   .editorconfig 를 덮어 «devkit 기본 위에 레포 .editorconfig» 를 한 명령으로 못 냄 → 판정과 고치기가 갈림).
const FIX_CMD = (rel) => `node .devkit/lint/runner/run.cjs --fix-format ${/^[\w./@+-]+$/.test(rel) ? rel : `'${rel.replace(/'/g, "'\\''")}'`}`;

// 포맷 안 맞는 줄 — ruff 가 그 파일을 실제로 포맷 검사하나(제외 설정이면 stdin 을 말없이 통과시킴 · ruff 0.15.12 실측 2026-11-15)
const FMT_CANARY_PY = "__devkit_fmt_canary__  =  1\n";
/** 파일에서 포맷을 끈 표시 — 있으면 통과여도 증명 안 함(ruff `fmt: off`·`fmt: skip` · prettier `prettier-ignore`). */
const fmtSuppressed = (text, lang) => (lang === "python" ? /#\s*fmt:\s*(off|skip)\b/ : /prettier-ignore/).test(String(text));
// 포맷 안 맞는 JS 줄 — 파일 끝에 붙여 prettier 가 그 파일을 실제로 검사하나 물음(ruff 카나리와 같은 꼴)
const FMT_CANARY_JS = "\nconst   __devkit_fmt_canary__  =  1\n";
/**
 * prettier 가 이 파일을 검사 없이 «맞음»으로 내나 — requirePragma(@format·@prettier 없음)·checkIgnorePragma(@noformat·@noprettier 있음)
 * 판정을 prettier 에 직접 물음(QA D3). 정규식으로 흉내 내면 prettier(맨 앞 docblock · 줄 첫머리 pragma)와 두 번 갈림(리뷰 F-03 →
 * 2차 F-01·F-02: 주석 중간 @format = 거짓 증명 · 본문 @noformat = 고치기가 «건너뜀») · prettier 3.8.4 카나리 실측 8사례 일치 2026-11-15.
 * 두 옵션이 다 꺼져 있으면 묻지 않음(건너뛸 길 없음).
 */
async function prettierSkipsFile(prettier, text, opts, abs) {
  if (!opts.requirePragma && !opts.checkIgnorePragma) return false;
  return prettier.check(`${text}${FMT_CANARY_JS}`, { ...opts, filepath: abs });
}

/** 작업트리에서 심볼릭 링크인가 — 실행기·lint-evidence 가 같이 씀(판정 한 곳 · 리뷰 2차 F-04·F-05). 없는 경로 = 아님. */
function isWorkingLink(root, rel) {
  try { return fs.lstatSync(path.join(root, rel)).isSymbolicLink(); } catch { return false; }
}

/**
 * ruff 가 이 파일을 포맷 검사하나 — 카나리 exit 1 = 대상 · 0 = 제외(ruff 는 제외 파일을 말없이 통과) · 그 밖 = 오류
 * (설정 오류 exit 2·실행 실패 status null 을 «제외»로 읽으면 실패가 «건너뜀» exit 0 으로 가려짐 — 리뷰 F-01).
 * @returns {{target: boolean} | {error: string}}
 */
function ruffFormatTarget(ruff, root, abs) {
  const r = spawnSync(ruff, ["format", "--check", "--force-exclude", "--stdin-filename", abs, "-"], { cwd: root, input: FMT_CANARY_PY, encoding: "utf8" });
  if (r.status === 1) return { target: true };
  if (r.status === 0) return { target: false };
  return { error: `ruff format exit ${r.status}${r.stderr ? `: ${String(r.stderr).trim().split("\n")[0]}` : ""}` };
}

function formatRuff(root, files, entries, proof = true, ruff = findRuff(root)) {
  if (!ruff) { for (const f of files) entries[f.rel].missing.push("ruff"); return; }
  for (const f of files) {
    const e = entries[f.rel];
    const abs = path.join(root, f.rel);
    const args = ["format", "--check", "--force-exclude", "--stdin-filename", abs, "-"];
    const run = spawnSync(ruff, args, { cwd: root, input: f.text, encoding: "utf8" });
    if (run.status === 1) { e.passed = false; e.violations.push({ tool: "format", rule: "ruff-format", line: null, message: `포맷 안 맞음 — 고치기: ${FIX_CMD(f.rel)}` }); continue; }
    if (run.status !== 0) { e.passed = false; e.error = `ruff format exit ${run.status}${run.stderr ? `: ${String(run.stderr).trim().split("\n")[0]}` : ""}`; continue; }
    if (!proof || fmtSuppressed(f.text, "python")) continue;
    const canary = ruffFormatTarget(ruff, root, abs);
    if (canary.error) { e.passed = false; e.error = canary.error; continue; }
    if (!canary.target) continue; // 제외된 파일 — 증명 없음
    e.ran.push({ kind: "format", rule: "ruff-format" });
  }
}

/**
 * prettier 설정 — CLI 와 같이 .editorconfig 를 합침(리뷰 C-02). 레포 prettier 설정 파일이 있으면 그것(+ .editorconfig),
 * 없으면 devkit 기본 위에 .editorconfig 값. devkit 기본도 없으면 null(내장값에 기대지 않음 → 증명 안 함).
 */
async function prettierOptions(prettier, root, abs) {
  const resolved = (await prettier.resolveConfig(abs, { editorconfig: true })) || {};
  if (await prettier.resolveConfigFile(abs)) return { opts: resolved, source: "repo" };
  const devkit = readJson(path.join(root, ".devkit", "lint", "prettier", "devkit.json"));
  return devkit ? { opts: { ...devkit, ...resolved }, source: "devkit" } : null;
}

/** prettier 모듈 — 파일 쪽 node_modules 부터(모노레포) · 없으면 null · 폴더별 한 번만 찾음(리뷰 C-10). */
const prettierByDir = new Map();
function loadPrettier(root, abs) {
  const key = `${root}\0${path.dirname(abs)}`;
  if (!prettierByDir.has(key)) {
    let m = null;
    try { m = require(require.resolve("prettier", { paths: [path.dirname(abs), root] })); } catch { m = null; }
    prettierByDir.set(key, m && typeof m.check === "function" ? m : null);
  }
  return prettierByDir.get(key);
}

async function formatPrettier(root, files, entries, proof = true) {
  const ignorePath = path.join(root, ".prettierignore");
  for (const f of files) {
    const e = entries[f.rel];
    const abs = path.join(root, f.rel);
    const prettier = loadPrettier(root, abs);
    if (!prettier) { e.missing.push("prettier"); continue; }
    try {
      const info = await prettier.getFileInfo(abs, { ignorePath: fs.existsSync(ignorePath) ? ignorePath : undefined });
      if (info.ignored || !info.inferredParser) continue; // 무시·지원 안 하는 파일 — 증명 없음
      const cfg = await prettierOptions(prettier, root, abs);
      if (!cfg) { e.missing.push("prettier-config"); continue; }
      const ok = await prettier.check(f.text, { ...cfg.opts, filepath: abs });
      if (!ok) { e.passed = false; e.violations.push({ tool: "format", rule: "prettier", line: null, message: `포맷 안 맞음(${cfg.source === "repo" ? "레포 설정" : "devkit 기본"}) — 고치기: ${FIX_CMD(f.rel)}` }); continue; }
      if (proof && !fmtSuppressed(f.text, "js") && !(await prettierSkipsFile(prettier, f.text, cfg.opts, abs))) e.ran.push({ kind: "format", rule: "prettier", config: cfg.source });
    } catch (err) {
      e.passed = false;
      e.error = `prettier 실패: ${String((err && err.message) || err).split("\n")[0]}`;
    }
  }
}

/**
 * 포맷 고치기 — 판정과 같은 설정으로 작업트리 파일을 다시 씀(ruff = `ruff format <파일>` · prettier = format() 결과).
 * 무시·제외·지원 안 하는 파일은 건드리지 않고 skipped 에 · 없는 경로·대상 아닌 경로는 오류(잘못 친 경로가 «고침 0개» exit 0 이면
 * 고쳤다고 읽힘 — 리뷰 C-11). @returns {{code:number, fixed:string[], skipped:string[], errors:string[]}}
 */
async function fixFormat(cwd, args) {
  const root = git(cwd, ["rev-parse", "--show-toplevel"]).trim();
  const rels = workingFiles(root, args);
  const fixed = [], skipped = [], errors = [];
  for (const a of args) if (!workingFiles(root, [a]).length) errors.push(`${a}: 없는 파일이거나 포맷 대상 아님`);
  const ignorePath = path.join(root, ".prettierignore");
  let ruff; // 첫 .py 에서 한 번만 찾음(리뷰 F-10)
  const jvmRels = [];
  for (const rel of rels) {
    const abs = path.join(root, rel);
    // 링크는 안 따라감 — 따라가면 레포 밖 파일을 다시 씀(QA W1)
    if (isWorkingLink(root, rel)) { errors.push(`${rel}: 심볼릭 링크라 건너뜀`); continue; }
    if (JVM_LANGS.has(langOf(rel))) { jvmRels.push(rel); continue; } // 도구마다 한 번에 — 아래
    if (langOf(rel) === "python") {
      if (ruff === undefined) ruff = findRuff(root);
      if (!ruff) { errors.push(`${rel}: ruff 없음`); continue; }
      const probe = ruffFormatTarget(ruff, root, abs);
      if (probe.error) { errors.push(`${rel}: ${probe.error}`); continue; }
      if (!probe.target) { skipped.push(rel); continue; } // 제외 파일 — 카나리가 안 걸림
      const r = spawnSync(ruff, ["format", "--force-exclude", abs], { cwd: root, encoding: "utf8" });
      if (r.status === 0) fixed.push(rel); else errors.push(`${rel}: ruff format exit ${r.status}`);
      continue;
    }
    const prettier = loadPrettier(root, abs);
    if (!prettier) { errors.push(`${rel}: prettier 없음`); continue; }
    try {
      const info = await prettier.getFileInfo(abs, { ignorePath: fs.existsSync(ignorePath) ? ignorePath : undefined });
      if (info.ignored || !info.inferredParser) { skipped.push(rel); continue; }
      const cfg = await prettierOptions(prettier, root, abs);
      if (!cfg) { errors.push(`${rel}: prettier 설정 없음(.devkit/lint/prettier/devkit.json)`); continue; }
      const text = fs.readFileSync(abs, "utf8");
      const out = await prettier.format(text, { ...cfg.opts, filepath: abs });
      // 고치기가 먼저 — 카나리는 «바뀐 게 없을 때 왜 없나»만 가름(«고침»·«건너뜀» 구분 · 리뷰 F-08). 카나리를 먼저 물으면 끝줄의
      //   `// prettier-ignore` 가 카나리를 덮어 판정이 막는 파일을 «건너뜀»으로 둠(재리뷰 R2-01 · prettier 3.8.4 실측)
      if (out === text && await prettierSkipsFile(prettier, text, cfg.opts, abs)) { skipped.push(rel); continue; }
      if (out !== text) fs.writeFileSync(abs, out);
      fixed.push(rel);
    } catch (err) { errors.push(`${rel}: ${String((err && err.message) || err).split("\n")[0]}`); }
  }
  if (jvmRels.length) jvm().fixJvm(root, jvmRels, { fixed, skipped, errors }, langOf);
  return { code: errors.length ? 1 : 0, fixed, skipped, errors };
}

/** missing 중 설치 누락이 아니라 레포 선택인 것 — 어느 eslint.config 아래에도 없는 파일 · 아직 안 깐 pyrefly(커밋 훅도 «증명 없음»으로 통과 · 설치 PR 이 깔기 전에 CI 가 깨지지 않게). */
const REPO_CHOICE_MISSING = new Set(["eslint-config", "pyrefly"]);

/** CI 대상 — `<ref>...HEAD` 에서 더하거나 바꾼 린트 대상 파일(지운 파일 제외). */
function sinceFiles(root, ref) {
  return rawPaths(git(root, ["-c", "core.quotePath=false", "diff", "--raw", "--no-abbrev", CHANGED_FILTER, "-z", `${ref}...HEAD`])).filter(isTarget);
}

/** 편집 검사 대상 — 레포 안 · 있는 파일 · 린트 대상만(레포 상대경로) · 절대경로도 받음. */
function workingFiles(root, args) {
  const out = [];
  for (const a of args) {
    const abs = path.resolve(root, a);
    const rel = path.relative(root, abs).split(path.sep).join("/");
    if (!rel || rel.startsWith("..") || path.isAbsolute(rel) || !isTarget(rel) || out.includes(rel)) continue;
    try { if (!fs.statSync(abs).isFile()) continue; } catch { continue; }
    out.push(rel);
  }
  return out;
}

const ARCH = path.join(__dirname, "..", "arch", "staged.cjs");
const HEX = path.join(__dirname, "hex.cjs");

/** 구조 판정 — 사본 없으면 { skipped } · 판정 오류(exit 2)도 통과 아님 · since = PR 범위(머지 기준점 대 HEAD) */
function archStaged(root, since) {
  if (!fs.existsSync(ARCH)) {
    // PR 게이트(since)에서 구조 선언이 있는데 판정 사본이 없으면 «도구 없음» — 통과로 읽지 않음(커밋 훅은 알림만)
    if (since && fs.existsSync(path.join(root, "rules", "architecture.json"))) return { exit: 2, state: "error", violations: [], lines: ["  - ✘ 구조 선언(rules/architecture.json)이 있는데 .devkit/lint/arch 사본이 없어 판정 못 함(lint-sync sync)"] };
    return { skipped: "구조 판정 없음(.devkit/lint/arch 미동기화 — lint-sync sync)" };
  }
  const r = require(ARCH).stagedCheck(root, since ? { since } : {});
  return { ...r, lines: require(ARCH).formatReport(r).filter((l) => /^[✘?⚠]/.test(l)).map((l) => `  - ${l}`) };
}

/** 증거의 arch 칸 — 무엇을 막았나가 아니라 예외·미판정·기존 위반(계획 결정 9 · 주간 집계 재료) */
const archEvidence = (a) => (a.skipped ? { skipped: a.skipped } : { state: a.state, exit: a.exit, violations: a.violations.length, allowed: a.allowed, undecided: a.undecided.length, existing: a.existing });

/** 검사할 파일 — CI = `<since>...HEAD` · 편집 = 넘긴 경로(링크 제외) · 커밋 = 스테이징. 못 구하면 던짐(통과 아님). */
function targetFiles(root, opts, since) {
  if (since) return sinceFiles(root, since);
  if (Array.isArray(opts.files)) return workingFiles(root, opts.files).filter((rel) => !isWorkingLink(root, rel));
  return stagedFiles(root).filter(isTarget);
}

/**
 * 정적 분석 모듈이 아예 없는 옛 사본(실행기만 복사한 꼴)은 건너뜀 — 사본 뒤처짐은 lint-sync check 가 잡음.
 * 모듈 «안»에서 다른 파일(static-baseline.cjs 등)을 못 찾은 오류는 삼키지 않고 던짐: MODULE_NOT_FOUND 메시지에 찾으려던 그 파일 이름이 있을 때만 «모듈 없음»(리뷰 R1-07).
 */
function loadOptional(file) {
  try { return require(file); } catch (e) {
    const missingSelf = e && e.code === "MODULE_NOT_FOUND" && String(e.message).split("\n")[0].includes(path.basename(file));
    if (!missingSelf) throw e;
    return null;
  }
}
function optional(file, fn) { const M = loadOptional(file); if (M) fn(M); }
async function optionalAsync(file, fn) { const M = loadOptional(file); if (M) await fn(M); }

/** 파이썬 타입 검사 — 판정 모듈이 없는 옛 사본(실행기만 복사한 꼴)은 «pyrefly 없음» 으로 둠(실패 아님 · 사본 뒤처짐은 lint-sync check 가 잡음). */
function typesOrMissing(root, py, entries, mode) {
  let T = null;
  try { T = require("./py-types.cjs"); } catch (e) { if (!e || e.code !== "MODULE_NOT_FOUND") throw e; }
  if (!T) { if (mode.report) for (const f of py) entries[f.rel].missing.push("pyrefly"); return; }
  T.typesPy(root, py, entries, mode, findPyrefly(root));
}

/** 기준 커밋 내용 판정(옛 위반 가리기용) — 증거 안 남김. 기준 트리를 푼 폴더에서 돌림 · 이름 바꾼 파일은 옛 경로로 판정. */
async function judgeBaseFiles(root, files, entries, base) {
  const tree = require("./diff-violations.cjs").baseTree(root, base, files.map((f) => f.oldRel));
  const asked = files.map((f) => ({ ...f, rel: f.oldRel }));
  const out = Object.fromEntries(files.map((f) => [f.oldRel, entries[f.rel]]));
  try { await judgeFiles(tree.dir, asked, out, true, null, true); }
  finally { tree.remove(); }
}

/** 파일마다 린트(eslint·ruff·semgrep·detekt·PMD)와 포맷(ruff format·prettier·ktlint·google-java-format) — 결과는 entries 에. */
async function judgeFiles(root, files, entries, editMode, since, wholeFile = false) {
  await lintJs(root, files.filter((f) => f.lang === "js"), entries, !editMode);
  const py = files.filter((f) => f.lang === "python");
  if (py.length) {
    const ruff = findRuff(root);
    lintRuff(root, py, entries, !editMode, ruff);
    lintSemgrep(root, py, entries, !editMode, editMode, since, wholeFile);
    formatRuff(root, py, entries, !editMode, ruff);
    typesOrMissing(root, py, entries, { proof: !editMode, report: !editMode || !!since, staged: !editMode && !since });
    optional("./py-static.cjs", (S) => S.staticPy(root, py, entries, { proof: !editMode, staged: !editMode && !since }, ruff));
  }
  const js = files.filter((f) => f.lang === "js");
  await optionalAsync("./js-static.cjs", (S) => S.staticJs(root, js, entries, { proof: !editMode, staged: !editMode && !since }, { configDirOf, loadESLint: (dir) => loadESLint(root, dir) }));
  await formatPrettier(root, files.filter((f) => f.lang === "js"), entries, !editMode);
  if (files.some((f) => JVM_LANGS.has(f.lang))) {
    jvm().formatJvm(root, files, entries, !editMode, FIX_CMD);
    require("./jvm-static.cjs").staticJvm(root, files, entries, !editMode);
  }
  for (const e of Object.values(entries)) e.missing = [...new Set(e.missing)]; // 린트·포맷이 같은 도구를 못 찾으면 한 번만(QA D8)
}

/**
 * 해석된 ESLint 설정의 `devkit/no-inline-hex` ignorePaths — { dir, patterns } · 옵션이 없거나 정규식이 깨지면 null(기본 면제).
 * 레포가 그 규칙에서 뺀 파일은 CI hex 판정에서도 뺌 — 두 판정의 면제를 한 곳에서(리뷰 C-03 · 사람 팝업 2026-11-30 «ESLint ignorePaths 를 CI 도 읽음»).
 */
function hexIgnoreOf(cfg, dir) {
  const v = cfg && cfg.rules && cfg.rules["devkit/no-inline-hex"];
  const opt = Array.isArray(v) ? v[1] : null;
  if (!opt || !Array.isArray(opt.ignorePaths)) return null;
  try { return { dir, patterns: opt.ignorePaths.map((p) => new RegExp(p, "i")) }; } catch { return null; } // 깨진 정규식은 ESLint 도 규칙 오류 — 기본 면제로 판정(넓게 막는 쪽)
}

/**
 * CI 만 — PR 이 base 대비 더한 줄의 인라인 hex(./hex.cjs)를 막는 위반으로. 기존 줄은 안 봄(사람 결정 2026-11-30 «새 hex 줄만 CI 에서 막음»).
 * 바뀐 줄을 못 구한 파일(null)은 파일 전체 — 결과를 버리는 쪽으로 빠지지 않음(changedLinesFor 와 같은 꼴). 판정 모듈이 없는 옛 사본은 건너뜀.
 */
function judgeAddedHex(root, files, entries, since) {
  const js = files.filter((f) => f.lang === "js");
  if (!js.length || !fs.existsSync(HEX)) return;
  const hex = require(HEX);
  const changed = changedLinesFor(root, js.map((f) => f.rel), true, since);
  for (const f of js) {
    const ig = entries[f.rel].hexIgnore;
    // 레포가 ignorePaths 를 둔 파일은 그 설정 폴더 기준 상대 경로로(ESLint 규칙이 eslint cwd 기준으로 대조하는 것과 같게)
    const hits = ig ? hex.findInlineHex(f.text, path.relative(ig.dir, path.join(root, f.rel)).split(path.sep).join("/"), changed[f.rel], ig.patterns)
      : hex.findInlineHex(f.text, f.rel, changed[f.rel]);
    if (!hits.length) continue;
    const e = entries[f.rel];
    e.passed = false;
    for (const h of hits) e.violations.push({ tool: "hex", rule: "hex-guard", line: h.line, message: `인라인 hex ${h.text} — ${hex.FIX_HINT}` });
  }
}

/**
 * CI 는 도구를 깔고 도는 자리 — 린터·설정 없음은 설치 누락이라 통과로 두면 거짓 초록(실패로) · eslint-config 없음은 레포 선택이라
 * 실패에서 빼되 «검사 안 함» 으로 남김(리뷰 C-04 · 빼기만 하면 ESLint 가 안 돈 파일이 «통과» 로만 찍힘 — 리뷰 F-02).
 */
function markCiAbsent(entries) {
  for (const e of Object.values(entries)) {
    const absent = e.missing.filter((m) => !REPO_CHOICE_MISSING.has(m));
    const chosen = e.missing.filter((m) => REPO_CHOICE_MISSING.has(m));
    if (absent.length && e.passed) { e.passed = false; e.error = `CI 에 없음: ${absent.join("·")}`; }
    if (chosen.length) e.unchecked = `검사 안 함(${chosen.join("·")} 없음 — 레포가 아직 안 깔았거나 ESLint 설정 밖에 둔 파일)`;
  }
}

/**
 * doc-rename 이 링크만 고친 파일(HEAD → 스테이지가 기록만으로 이어짐) — 파일 전체 린트 의무에서 뺌(제안 2026-11-19-tool-path-rewrite-whole-file-gates).
 * 판정 = ./tool-edits.cjs(api-errors 게이트와 같은 판정) · 기록을 못 읽거나 HEAD 에 없는 파일·한 줄 더 고친 파일은 그대로 검사.
 */
function toolRewrites(root, rels) {
  const show = (spec) => { try { return git(root, ["cat-file", "-p", spec]); } catch { return null; } };
  try { const te = require("./tool-edits.cjs"); return te.partition(root, rels, { file: (rel) => rel, before: (rel) => show(`HEAD:${rel}`), after: (rel) => show(`:${rel}`), trees: { before: te.treeExists(root, "HEAD"), after: te.treeExists(root), moves: te.treeMoves(root, "HEAD") } }).rewrites; }
  catch { return []; } // 판정 모듈이 없는 옛 동기화·못 읽음 = 빼지 않음(기록 없는 파일은 내용을 안 읽음 — 리뷰 C-03)
}

/** 뺀 파일의 증거 — 아무 규칙도 증명 안 함(ran 비움) · 왜 안 돌았는지 excluded 로(리뷰가 계속 봄). */
const excludedEntries = (root, rels, excluded) => Object.fromEntries(rels.map((rel) => [rel, { blob: git(root, ["rev-parse", `:${rel}`]).trim(), lang: langOf(rel), ran: [], passed: true, missing: [], excluded }]));

/** devkit 원본 그대로의 배선 사본을 가름 → { wired, rest } · readText = 이 모드가 검사할 내용(스테이징 · 작업트리). 못 읽거나 판정 모듈이 없으면 검사하는 쪽. */
function splitWired(rels, readText) {
  const W = loadOptional("./wired-copy.cjs");
  const list = W ? W.readList() : {};
  const isWired = (rel) => { try { return W.isListed(readText(rel), list); } catch { return false; } };
  const wired = Object.keys(list).length ? rels.filter(isWired) : [];
  return { wired, rest: rels.filter((rel) => !wired.includes(rel)) };
}
const wiredLine = (rels) => `  ↳ devkit 이 깐 사본 ${rels.length}개는 린트에서 뺐습니다(원본과 내용이 같음 · 한 글자라도 고치면 다시 검사): ${rels.join(", ")}`;

const rewritesLine = (rels) => `  ↳ 도구 경로 치환만 든 파일 ${rels.length}개는 린트에서 뺐습니다(doc-rename 기록과 앞뒤 내용이 같음 · 한 줄이라도 더 고치면 다시 검사): ${rels.join(", ")}`;

/** 커밋 훅 증거 — 기존 증거에 이번 파일을 덮어 원자적으로 씀(«무엇이 돌았나»만 · 위반 내용은 편집 검사 몫). */
function writeEvidence(root, entries, arch) {
  for (const e of Object.values(entries)) delete e.violations;
  const evPath = path.resolve(root, git(root, ["rev-parse", "--git-path", "devkit/lint-evidence.json"]).trim());
  const prev = readJson(evPath);
  const merged = { version: 1, at: new Date().toISOString(), files: { ...((prev && prev.version === 1 && prev.files) || {}), ...entries }, arch: archEvidence(arch) };
  fs.mkdirSync(path.dirname(evPath), { recursive: true });
  const tmpPath = `${evPath}.${process.pid}.tmp`;
  fs.writeFileSync(tmpPath, JSON.stringify(merged, null, 2) + "\n");
  fs.renameSync(tmpPath, evPath);
  return evPath;
}

/** 막지 않은 옛 위반의 합계 문구 — 파일별 줄은 detailLines. */
function oldNote(entries) {
  const n = Object.values(entries).reduce((sum, e) => sum + (e.old || 0), 0);
  return n ? ` · 옛 위반 ${n}건(막지 않음)` : "";
}

function editReport(files, entries, details, arch) {
  const report = Object.fromEntries(Object.entries(entries).map(([k, e]) => [k, { passed: e.passed, violations: e.violations, missing: e.missing, ...(e.error ? { error: e.error } : {}), ...(e.ignored ? { ignored: true } : {}) }]));
  const failed = Object.values(report).filter((e) => !e.passed).length;
  const archNote = arch && arch.skipped ? ` · ${arch.skipped}` : "";
  const archFail = arch && arch.exit ? `구조 판정(exit ${arch.exit} · 새 위반 ${(arch.violations || []).length}개)` : "";
  const parts = [failed ? `막는 린트 위반·실행 오류 ${failed}개 파일` : "", archFail].filter(Boolean);
  const allDetails = arch && !arch.skipped ? [...details, ...arch.lines] : details;
  return { code: parts.length ? 1 : 0, message: parts.length ? `${parts.join(" · ")}${archNote}` : `린트 통과 ${files.length}개${archNote}`, files: report, details: allDetails };
}

function commitReport(files, entries, evPath, details, arch) {
  const failed = files.filter((f) => !entries[f.rel].passed).map((f) => `${f.rel}${entries[f.rel].error && !entries[f.rel].env ? `(${entries[f.rel].error})` : ""}`);
  const unproven = files.filter((f) => entries[f.rel].passed && entries[f.rel].missing.length).map((f) => `${f.rel}(${entries[f.rel].missing.join("·")} 없음)`);
  const note = (unproven.length ? ` · 증명 없음: ${unproven.join(", ")}` : "") + (arch.skipped ? ` · ${arch.skipped}` : " · 구조는 스테이징한 새 의존만 봄(전체 대조는 PR 전·CI)") + oldNote(entries);
  if (arch.exit) failed.push(`구조 판정(exit ${arch.exit} · 새 위반 ${(arch.violations || []).length}개)`);
  const allDetails = arch.skipped ? details : [...details, ...arch.lines];
  return { code: failed.length ? 1 : 0, message: failed.length ? `막는 린트 위반·실행 오류: ${failed.join(", ")}${note}` : `린트 통과 ${files.length}개 · 증거 기록${note}`, evPath, details: allDetails };
}

/**
 * 판정에 쓸 사본 목록. CI 는 .devkit/lint 를 base 판으로 덮음(lint-gate.yml) — PR 이 새 언어를 sync 해 올렸으면 그 언어의 파일만
 * HEAD 에서 꺼냄(base 에 없어 덮을 규칙이 없음 · 이미 있는 base 파일은 안 건드림).
 */
function copyManifest(root, since) {
  const dir = path.join(root, ".devkit", "lint");
  const manifest = readJson(path.join(dir, "manifest.json"));
  if (!since || !manifest || !Array.isArray(manifest.languages)) return manifest;
  let head;
  try { head = JSON.parse(git(root, ["show", "HEAD:.devkit/lint/manifest.json"])); } catch { return manifest; } // 못 읽음 = base 판정 그대로(막는 쪽)
  const added = (head.languages || []).filter((l) => !manifest.languages.includes(l));
  if (!added.length) return manifest;
  for (const rel of Object.keys(head.files || {})) {
    const to = path.join(dir, rel);
    if (rel.split("/").includes("..") || fs.lstatSync(to, { throwIfNoEntry: false })) continue;
    fs.mkdirSync(path.dirname(to), { recursive: true });
    fs.writeFileSync(to, git(root, ["show", `HEAD:.devkit/lint/${rel}`]));
  }
  return { ...manifest, languages: [...manifest.languages, ...added] };
}

/** lint-sync 가 언어를 골라 깐 사본에서 안 깐 언어의 파일은 조용히 넘기지 않고 실패(#3948). 옛 목록(languages 없음)은 전부 깔린 것. */
function failUncopied(manifest, files, entries) {
  if (!manifest || !Array.isArray(manifest.languages)) return;
  for (const f of files) {
    if (/(^|\/)node_modules\//.test(f.rel)) continue; // lint-sync 도 언어로 안 셈 — 막으면 sync 로 못 풂
    if (!manifest.languages.includes(f.lang)) Object.assign(entries[f.rel], { passed: false, error: `${f.lang} 규칙 사본이 없음 — devkit 의 lint-sync sync 를 다시 실행해 커밋` });
  }
}

/**
 * @param {string} cwd
 * @param {{files?: string[], since?: string}} [opts] files = 편집 직후 검사(작업트리 내용 · 증거 안 씀 · 위반 목록만) ·
 *   since = CI 검사(<since>...HEAD 의 바뀐 파일 · 작업트리 = PR head · 증거 안 씀 · 린터·설정 없음 = 실패(eslint.config 밖 파일은 «검사 안 함» 표시만) · 빈 문자열 = 사용법 exit 2) —
 *   둘 다 없으면 커밋 훅 검사(스테이징 내용 · 증거 기록) · 린트(eslint·ruff·semgrep)와 포맷(ruff format·prettier)을 함께 판정
 */
async function run(cwd, opts = {}) {
  let root;
  try { root = git(cwd, ["rev-parse", "--show-toplevel"]).trim(); } catch { return { code: 2, message: "git 레포가 아님" }; }
  if (opts.since !== undefined && (typeof opts.since !== "string" || !opts.since)) return { code: 2, message: "--changed-since 의 ref 가 비어 있음", files: {} }; // 빈 ref 를 커밋 훅 모드로 떨구면 CI 거짓 초록(리뷰 C-05)
  const since = opts.since || null; // CI — PR 범위의 바뀐 파일(작업트리 = PR head)
  const editMode = Array.isArray(opts.files) || !!since;
  let rels;
  try { rels = targetFiles(root, opts, since); }
  catch (err) { return { code: 1, message: `바뀐 파일 목록을 못 구함${since ? `(${since})` : ""}: ${String((err && err.message) || err).split("\n")[0]}`, files: {} }; } // 못 구함 = 통과 아님
  const rewrites = editMode ? [] : toolRewrites(root, rels); // 커밋 훅만 — 편집 검사·CI 는 기록과 대조할 «사람 커밋 전» 판이 아님
  const inWork = (rel) => fs.readFileSync(path.join(root, rel), "utf8");
  const { wired, rest } = splitWired(rels.filter((rel) => !rewrites.includes(rel)), editMode ? inWork : (rel) => git(root, ["cat-file", "blob", `:${rel}`]));
  const files = rest.map((rel) => ({ rel, lang: langOf(rel) }));
  const skippedLines = [...(rewrites.length ? [rewritesLine(rewrites)] : []), ...(wired.length ? [wiredLine(wired)] : [])];
  const skippedEntries = () => ({ ...(rewrites.length ? excludedEntries(root, rewrites, require("./tool-edits.cjs").EXCLUDED) : {}), ...(wired.length ? excludedEntries(root, wired, require("./wired-copy.cjs").EXCLUDED) : {}) });
  const arch = editMode ? (since && opts.arch ? archStaged(root, since) : null) : archStaged(root); // PR 게이트(--with-arch)만 CI 꼴에도 구조 판정
  if (!files.length && !editMode && skippedLines.length) return commitReport(files, skippedEntries(), writeEvidence(root, skippedEntries(), arch), [...skippedLines, ...(arch.skipped ? [] : arch.lines)], arch);
  if (!files.length) {
    if (arch && arch.exit) return { code: 1, message: `구조 판정 실패(exit ${arch.exit})`, files: {}, details: arch.lines };
    return { code: 0, message: editMode ? "린트 대상 없음" : "스테이징된 린트 대상 없음", files: {}, ...(arch && !arch.skipped && arch.lines.length ? { details: arch.lines } : {}) };
  }
  const entries = {};
  for (const f of files) {
    f.blob = editMode ? null : git(root, ["rev-parse", `:${f.rel}`]).trim();
    f.text = editMode ? fs.readFileSync(path.join(root, f.rel), "utf8") : git(root, ["cat-file", "blob", f.blob]);
    entries[f.rel] = { blob: f.blob, lang: f.lang, ran: [], passed: true, missing: [], violations: [] };
  }
  const manifest = copyManifest(root, since); // 판정 전 — 린터가 사본 설정을 읽음
  await judgeFiles(root, files, entries, editMode, since);
  await optionalAsync("./diff-violations.cjs", (D) => D.dropOld(root, files, entries, { editMode, since }, { git, changedLines: changedLinesFor, judge: judgeBaseFiles }));
  if (since) { judgeAddedHex(root, files, entries, since); markCiAbsent(entries); }
  failUncopied(manifest, files, entries);
  const details = detailLines(entries);
  details.push(...skippedLines);
  if (editMode) return editReport(files, entries, details, arch);
  return commitReport(files, entries, writeEvidence(root, { ...entries, ...skippedEntries() }, arch), details, arch);
}

/**
 * 사람이 읽을 위반 줄 — 파일:줄 규칙 · 문구(고칠 명령 포함). 커밋 훅·CI 로그에 파일·규칙·고칠 명령이 보이게(리뷰 C-03).
 * CI 에서 레포 선택으로 검사 안 한 파일도 한 줄(리뷰 F-02).
 * 포맷 위반이 있으면 재포맷을 따로 커밋하라는 줄 하나(설계 RISK-01 — 로직 변경과 섞이면 리뷰가 못 읽음).
 */
function detailLines(entries) {
  const out = [];
  const envSeen = new Set(); // 환경 없음은 파일 수와 상관없이 한 줄
  for (const [rel, e] of Object.entries(entries)) {
    for (const v of e.violations || []) out.push(`  - ${rel}${v.line ? `:${v.line}` : ""} ${v.rule || v.tool} — ${v.message || ""}`.trimEnd());
    if (e.error && !(e.env && envSeen.has(e.error))) out.push(`  - ${rel} — ${e.error}`);
    if (e.env) envSeen.add(e.error);
    if (e.unchecked) out.push(`  - ${rel} — ${e.unchecked}`);
    if (e.unmeasured) out.push(`  - ${rel} — ${e.unmeasured}`);
    if (e.old) out.push(`  ↳ ${rel} — 이 파일의 옛 위반 ${e.old}건(이번 변경 밖 · 막지 않음)`);
  }
  if (Object.values(entries).some((e) => (e.violations || []).some((v) => v.tool === "format"))) out.push("  ↳ 오래된 파일의 첫 재포맷은 로직 변경과 따로 커밋(예: «정리(포맷): …»)");
  return out;
}

/**
 * 인자 — `--files <경로>... [--json]` = 편집 직후 검사 · `--changed-since <ref>`·`--changed-since=<ref>` (+ `--json` 어느 자리든) = CI 검사(PR 범위 · 증거 안 씀 · 린터·설정 없음 = 실패 · eslint.config 밖 파일 = «검사 안 함» 표시) · 그 밖 = 커밋 훅 검사(위치 인자는 무시).
 * lint-staged·pre-commit 은 실행기에 파일 경로를 붙여 부름 — 옛 실행기도 무시했으니 사용법 오류로 막으면 그 레포의 커밋이 전부 막힘(리뷰 #1717 F1).
 * `--files` 뒤에 경로가 없거나 모르는 플래그면 null(사용법).
 */
function parseArgs(argv) {
  const at = argv.findIndex((a) => a === "--changed-since" || a.startsWith("--changed-since="));
  if (at >= 0) return parseSince(argv, at);
  if (argv[0] !== "--files") return { opts: {}, json: false };
  const json = argv.includes("--json");
  const rest = argv.slice(1).filter((a) => a !== "--json");
  if (!rest.length || rest.some((a) => a.startsWith("--"))) return null;
  return { opts: { files: rest }, json };
}

/** CI 꼴 — `--changed-since <ref>`·`--changed-since=<ref>` 가 어느 자리에 있든(앞에 --json 이 와도) · ref 하나만 · 빈 ref·남는 인자는 사용법(리뷰 C-05). */
function parseSince(argv, at) {
  const eq = argv[at].startsWith("--changed-since=");
  const ref = eq ? argv[at].slice("--changed-since=".length) : argv[at + 1];
  const rest = argv.filter((a, i) => i !== at && !(!eq && i === at + 1) && a !== "--json" && a !== "--with-arch");
  if (!ref || ref.startsWith("-") || rest.length) return null;
  return { opts: { since: ref, ...(argv.includes("--with-arch") ? { arch: true } : {}) }, json: argv.includes("--json") };
}

/**
 * `--create-baseline` — 폴더에 git 이 아는 .py 가 있으면 pyrefly 기준선(py-types.cjs)과 ruff 정적 분석 기준선(py-static.cjs) ·
 * JS 계열이 있으면 eslint 정적 분석 기준선(js-static.cjs) · .kt·.kts 가 있으면 ktlint·detekt 기준선(jvm-baseline.cjs) ·
 * 아무 언어도 없으면 옛 동작(JVM 쪽 «.kt 없음» 실패)으로. 폴더 안 하위 프로젝트 파일은 각 도구가 자기 몫만.
 * @returns {Promise<{code:number, lines:string[]}>}
 */
async function createBaselines(root, abs) {
  const rel = path.relative(root, abs).split(path.sep).join("/");
  const ls = spawnSync("git", ["-c", "core.quotePath=false", "ls-files", "-z", "--", rel || "."], { cwd: root, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
  const known = splitWired(ls.status === 0 ? ls.stdout.split("\0").filter(Boolean) : [], (f) => (langOf(f) ? fs.readFileSync(path.join(root, f), "utf8") : "")).rest; // 배선 사본의 위반을 기준선에 담지 않음
  const py = known.filter((f) => f.endsWith(".py"));
  const js = known.filter((f) => langOf(f) === "js" && isTarget(f));
  const jvmHas = known.some((f) => /\.kts?$/.test(f));
  if ((!py.length && !js.length) || rel.startsWith("..")) return jvm_baseline().createBaseline(root, abs);
  const parts = [];
  if (py.length) {
    parts.push(require("./py-types.cjs").createPyBaseline(root, rel, py, findPyrefly(root)));
    parts.push(require("./py-static.cjs").createStaticBaseline(root, rel, py, findRuff(root)));
  }
  if (js.length) parts.push(await require("./js-static.cjs").createStaticBaseline(root, rel, js, { configDirOf, loadESLint: (dir) => loadESLint(root, dir) }));
  const kt = jvmHas ? jvm_baseline().createBaseline(root, abs) : null;
  const ktErrors = kt && kt.code ? kt.lines.slice(1).filter((l) => !/ 만듦\(| 이미 있음 | 만들지 않음/.test(l)) : [];
  const errors = [...parts.flatMap((p) => p.errors), ...ktErrors];
  const head = errors.length ? `✖ devkit baseline — ${rel || "."}: 실패 ${errors.length}건` : `✓ devkit baseline — ${rel || "."}`;
  const tail = errors.length ? [] : ["  ↳ 만든 기준선은 «기록(기준선)» 별도 커밋으로 — 그 뒤 새 위반만 막힘"];
  const ktOk = kt ? kt.lines.slice(1).filter((l) => / 만듦\(| 이미 있음 | 만들지 않음/.test(l)) : [];
  return { code: errors.length ? 1 : 0, lines: [head, ...parts.flatMap((p) => p.lines), ...ktOk, ...errors, ...tail] };
}
const jvm_baseline = () => require("./jvm-baseline.cjs");

if (require.main === module && process.argv[2] === "--fix-format") {
  const paths = process.argv.slice(3);
  if (!paths.length || paths.some((a) => a.startsWith("--"))) { console.error("사용: node .devkit/lint/runner/run.cjs --fix-format <경로>..."); process.exitCode = 2; }
  else fixFormat(process.cwd(), paths).then((r) => {
    console.error(`${r.code ? "✖" : "✓"} devkit format — 고침 ${r.fixed.length}개${r.fixed.length ? `: ${r.fixed.join(", ")}` : ""}`);
    if (r.skipped.length) console.error(`  - 건너뜀(무시·제외): ${r.skipped.join(", ")}`);
    for (const x of r.errors) console.error(`  - ${x}`);
    process.exitCode = r.code;
  }, (e) => { console.error(`✖ devkit format — 실행 실패: ${e && e.message}`); process.exitCode = 1; });
} else if (require.main === module && process.argv[2] === "--create-baseline") {
  const dirs = process.argv.slice(3);
  if (dirs.length !== 1 || dirs[0].startsWith("--")) { console.error("사용: node .devkit/lint/runner/run.cjs --create-baseline <프로젝트 폴더>(\".\" = 레포 루트)"); process.exitCode = 2; }
  else {
    Promise.resolve().then(() => createBaselines(git(process.cwd(), ["rev-parse", "--show-toplevel"]).trim(), path.resolve(process.cwd(), dirs[0]))).then((r) => {
      for (const l of r.lines) console.error(l);
      process.exitCode = r.code;
    }, (e) => { console.error(`✖ devkit baseline — 실행 실패: ${e && e.message}`); process.exitCode = 1; });
  }
} else if (require.main === module) {
  const args = parseArgs(process.argv.slice(2));
  if (!args) { console.error("사용: node .devkit/lint/runner/run.cjs [--files <경로>... [--json] | --changed-since <ref> [--with-arch] [--json]]"); process.exitCode = 2; return; }
  run(process.cwd(), args.opts).then((r) => {
    if (args.json) process.stdout.write(`${JSON.stringify({ code: r.code, message: r.message, files: r.files || {} })}\n`);
    else { console.error(`${r.code ? "✖" : "✓"} devkit lint — ${r.message}`); for (const l of r.details || []) console.error(l); }
    process.exitCode = r.code;
  },
    (e) => { console.error(`✖ devkit lint — 실행 실패: ${e && e.message}`); process.exitCode = 1; });
}
module.exports = { LIST_MERGED_RULES, CHANGED_FILTER, rawPaths, isWorkingLink, langOf, isTarget, parseRuffSettings, ruffRan, devkitRuffCodes, eslintRan, semgrepRules, changedLineMap, unquoteGitPath, suppressions, dropSuppressed, fmtSuppressed, run, parseArgs, fixFormat };
