#!/usr/bin/env node
// vendored from devkit v1.12.0 tools/check-exit-only-tests.js
"use strict";
/**
 * 종료코드만 보는 시험 검출 — 게이트를 스폰해놓고 exit 코드만 단언하는 테스트를 찾는다.
 *
 * **왜(실사고 2026-08-14 · 한 세션에서 네 번).** 차단 게이트를 재는 시험을 짜면서 `exit` 코드만
 * 단언했다. 그러면 게이트가 **다른 이유로** 막아도 통과한다 — 재려던 게이트엔 도달조차 못 했는데
 * 초록이다. 실제로 이렇게 새어나갔다:
 *   1. TDD 게이트가 먼저 차단해 전체테스트 게이트엔 도달 못 함 → exit 1 이라 초록
 *   2. `NODE_TEST_CONTEXT` 가 자식에 새어 중첩 `node --test` 가 실패해도 exit 0 → 초록
 *   3. 로컬 dev / CI oper 로 재는 대상이 갈림 → 로컬 초록, CI 빨강
 * 셋 다 **「맞는 이유로 막혔는지」를 문자열로 단언**하자 바로 드러났다.
 *
 * [tests.md](../rules/dev-team/tests.md) 는 「단언은 경계를 넘는 최종 산출물에」의 자리.
 * **게이트를 재는 시험에서 그 산출물은 exit 코드가 아니라 «막힌 사유 문자열»이다** — 이 도구는
 * 그 한 줄을 결정적으로 강제한다(사람 주의력에 기댄 안전은 안전이 아니다).
 *
 * 판정: 한 `test(...)` 블록 안에서
 *   1. `spawnSync`·`execFileSync`·`execSync` 로 **이 레포의 훅·도구**(`hooks/`·`tools/`)를 띄우고
 *   2. `.status`·`.code` 를 보면서
 *   3. `.stderr`·`.stdout`(또는 그걸 담은 필드)을 **한 번도 안 보면** → 검출.
 *
 * 오탐이 나올 수 있다(정말 exit 코드만 재는 게 맞는 시험도 있다). 그래서 **천장 방식**이다 —
 * 현재값을 얼려두고 «늘지 않는 것»만 강제한다(`docs/eval/exit-only-ceiling.json`). 정당한 예외는
 * 그 시험에 `devkit:exit-only-ok <사유>` 주석 한 줄을 달면 분모에서 빠진다(diff 에 남아 사람이 검토).
 *
 * 사용:
 *   node tools/check-exit-only-tests.js            # 천장 대비 검사(초과면 exit 1)
 *   node tools/check-exit-only-tests.js --list     # 검출 목록만
 *   node tools/check-exit-only-tests.js --update   # 천장을 현재값으로 재동결(사람 승인 후)
 */

const fs = require("fs");
const path = require("path");

/** 이 레포의 훅·도구를 띄우는 호출인가를 보는 표지 — 남의 바이너리 실행은 대상이 아니다. */
const SPAWN_RE = /(spawnSync|execFileSync|execSync)\s*\(/;
// 앞 경계 — `.githooks/` 같은 남의 폴더 이름 오탐(lint-guide 시험 · R9 수정 뒤 드러남)
const OURS_RE = /(?<![\w.-])(hooks|tools)\//;
/** 종료코드를 보는 표지. */
const EXIT_RE = /\.(status|code)\b|\bexitCode\b/;
/** 사유(문자열)를 보는 표지 — 필드명이 무엇이든 stdout/stderr 계열을 만지면 인정. */
const REASON_RE = /\.(stderr|stdout)\b|\b(err|out|tail|notice|message|msg|output)\b/;
/** 사람이 검토한 예외 표시. */
const WAIVER_RE = /devkit:exit-only-ok\b/;

const CEILING_REL = path.join("docs", "eval", "exit-only-ceiling.json");

// 정규식 리터럴이 올 수 있는 앞 토큰 — 그 밖의 `/` 는 나눗셈
const REGEX_PREV_RE = /^(?:[(,=:[!&|?{};+\-*%<>~^]|return|typeof|case|do|else|in|of|void|yield|await|throw|new|delete)$/;

/** 따옴표 문자열 안쪽을 가림. 끝 따옴표 다음 위치. */
function skipQuoted(src, out, i, q, fill) {
  let j = i + 1;
  for (; j < src.length && src[j] !== q && src[j] !== "\n"; j++) {
    if (src[j] === "\\") out[j++] = fill;
    out[j] = fill;
  }
  return j + 1;
}

/** 템플릿 리터럴(`${}` 안 중첩 포함) 안쪽을 가림. 닫는 백틱 다음 위치. */
function skipTemplate(src, out, i, fill) {
  const blank = (k) => { if (src[k] !== "\n") out[k] = fill; };
  let j = i + 1;
  while (j < src.length && src[j] !== "`") {
    if (src[j] === "\\") { blank(j++); blank(j++); continue; }
    if (src[j] !== "$" || src[j + 1] !== "{") { blank(j++); continue; }
    blank(j++); blank(j++);
    // ${} 안은 본체 규칙으로 — 따옴표·백틱·중괄호만 보면 `/'/g` 의 따옴표가 문자열 시작으로 읽혀 템플릿 경계 뒤집힘(PR 2566 리뷰 C-13)
    const e = scanCode(src, out, j, fill, true);
    // 주석이 공백으로 지운 자리는 그대로 — fill "\0" 쪽이 주석을 문자열로 되살리던 길(만들기 규칙 1b QA Q4-04)
    for (; j < e; j++) if (!(out[j] === " " && !/\s/.test(src[j]))) blank(j);
    if (j < src.length) blank(j++); // 닫는 }
  }
  return j + 1;
}

/** 정규식 리터럴 안쪽을 가림(문자 집합 속 `/` 포함). 같은 줄에서 안 닫히면 정규식 아님 → -1. */
function skipRegex(src, out, i, fill) {
  let j = i + 1, inClass = false;
  for (; j < src.length && src[j] !== "\n"; j++) {
    if (src[j] === "\\") { j++; continue; }
    if (src[j] === "[") inClass = true;
    else if (src[j] === "]") inClass = false;
    else if (src[j] === "/" && !inClass) break;
  }
  if (src[j] !== "/") return -1;
  for (let k = i + 1; k < j; k++) out[k] = fill;
  for (j++; /[a-z]/.test(src[j] || ""); j++);
  return j;
}

/**
 * 문자열·템플릿·주석·정규식 리터럴 안쪽을 가린 같은 길이 사본(줄바꿈 유지 · 주석은 늘 공백).
 * 왜: `// don't` 의 따옴표·`/\(/` 의 괄호가 블록 경계를 삼키고, 템플릿 속 고정물 `test(` 가 블록으로 잘림(리뷰 R9).
 * `fill` = 문자열·정규식 안쪽 채움 글자 — check-vacuous-empty 가 "\0" 으로 문자열 공백을 코드 공백과 가름.
 * @param {string} src @param {string} [fill] @returns {string}
 */
function maskCode(src, fill = " ") {
  const out = src.split("");
  scanCode(src, out, 0, fill, false);
  return out.join("");
}

/** 코드 자리 훑기 — 문자열·템플릿·주석·정규식 안쪽을 out 에 가림. inInterp 면 짝 맞는 `}` 위치에서 돌아옴(템플릿 `${}` 안). */
function scanCode(src, out, i, fill, inInterp) {
  let prev = "", depth = 0;
  const parens = []; // 여는 괄호마다 if·while·for·with 머리인가 — 그 닫는 `)` 뒤 `/` 는 정규식(나눗셈으로 읽어 `//` 부터 주석으로 지우던 길 · 만들기 규칙 1b QA Q4-04)
  while (i < src.length) {
    const c = src[i], d = src[i + 1];
    if (inInterp && c === "}" && depth === 0) return i;
    if (inInterp && (c === "{" || c === "}")) { depth += c === "{" ? 1 : -1; prev = c; i++; continue; }
    if (c === "/" && d === "/") { for (; i < src.length && src[i] !== "\n"; i++) out[i] = " "; continue; }
    if (c === "/" && d === "*") {
      const e = src.indexOf("*/", i + 2), end = e < 0 ? src.length : e + 2;
      for (; i < end; i++) if (src[i] !== "\n") out[i] = " ";
      continue;
    }
    if (c === '"' || c === "'") { i = skipQuoted(src, out, i, c, fill); prev = c; continue; }
    if (c === "`") { i = skipTemplate(src, out, i, fill); prev = c; continue; }
    if (c === "/" && (prev === "" || REGEX_PREV_RE.test(prev))) {
      const e = skipRegex(src, out, i, fill);
      if (e > 0) { i = e; prev = "/x/"; continue; }
    }
    if (/\s/.test(c)) { i++; continue; }
    if (/[\w$]/.test(c)) { const w = /^[\w$]+/.exec(src.slice(i, i + 64))[0]; prev = w; i += w.length; continue; }
    if (c === "(") parens.push(/^(?:if|while|for|with)$/.test(prev));
    prev = c === ")" && parens.pop() ? ";" : c;
    i++;
  }
  return i;
}

/** 가린 사본에서 `open` 의 짝 괄호 위치(없으면 끝). */
function closeParen(code, open) {
  let depth = 0, i = open;
  for (; i < code.length; i++) {
    if (code[i] === "(") depth++;
    else if (code[i] === ")" && --depth === 0) break;
  }
  return i;
}

/**
 * 시험 블록 괄호 짝 자르기 — 정규식 한 방 자르기는 중첩 test 에서 어긋남.
 * 여는 이름은 인자 — check-vacuous-empty 가 `it`·`beforeAll`·`describe` 까지 같은 자르기로 재사용.
 * `modifiers` 는 켤 때만 `.only`·`.skip`·`.concurrent`·`.each(표)` 를 받음 — 기본값은 이 도구의 천장 게이트 범위(`test(` 만) 고정(리뷰 R1).
 * @param {string} src @param {string[]} [names] @param {{modifiers?:boolean}} [opts]
 * @returns {Array<{title:string, body:string, code:string, line:number, opener:string, start:number, end:number}>}
 */
function testBlocks(src, names = ["test"], opts = {}) {
  const code = maskCode(src);
  const mods = opts.modifiers ? "((?:\\.(?:only|skip|concurrent|each))*)" : "()";
  const re = new RegExp(`(^|\\n)[ \\t]*(${names.join("|")})${mods}\\s*\\(`, "g");
  const out = [];
  let m, lineAt = 0, line = 1; // 줄 번호는 앞 블록 자리부터 누적(블록마다 앞 원문 전체를 자르면 제곱 · PR #3755 CI 4.2초)
  const lineOf = (pos) => {
    if (pos < lineAt) { lineAt = 0; line = 1; } // `.each(표)` 뒤 여는 괄호로 건너뛴 다음 일치가 앞자리일 때
    for (; lineAt < pos; lineAt++) if (src.charCodeAt(lineAt) === 10) line++;
    return line;
  };
  while ((m = re.exec(code))) {
    let open = re.lastIndex - 1;
    if (m[3].includes(".each")) {
      const after = closeParen(code, open) + 1;
      const next = after + (/^\s*/.exec(code.slice(after))[0].length);
      if (code[next] !== "(") continue;
      open = next;
    }
    const i = closeParen(code, open);
    const body = src.slice(open, i + 1);
    const title = (body.match(/^\(\s*(["'`])([\s\S]*?)\1/) || [])[2] || "(제목 없음)";
    out.push({ title, body, code: code.slice(open, i + 1), line: lineOf(open), opener: m[2], start: m.index + m[1].length, end: i + 1 });
  }
  return out;
}

// 우리 훅·도구를 띄울 수 없다고 확실한 «남의 프로그램» 닫힌 목록 — 이 밖(셸·실행기·모르는 이름)은 면제하지 않고 종전 판정을 유지(보수적).
// 셸 이름 목록을 따로 안 적고 shell-invocation 의존도 안 가짐: 이 도구는 소비 레포로 복사되는 엔진 사본이라 새 의존이 사본 묶음을 깨뜨림
const FOREIGN_PROGRAMS = new Set(["git", "gh"]);

/**
 * 스폰 호출이 전부 «남의 프로그램 리터럴»(git 등)이고 인자에 우리 경로가 없는가. 순수.
 * 시험이 도구를 require 로만 부르고 git 만 띄우면 본문의 `tools/` 글자는 스폰 대상이 아니다(지적 da618bb2c729).
 * 호출을 하나도 못 읽으면(문자열·주석 속 스폰) false — 종전 판정을 그대로 둔다.
 * @param {string} body test(...) 블록 전문
 * @returns {boolean}
 */
function spawnsOnlyForeignPrograms(body) {
  const code = maskCode(body);
  const re = new RegExp(SPAWN_RE.source, "g");
  let calls = 0;
  while (re.exec(code)) {
    const open = re.lastIndex - 1;
    const args = body.slice(open + 1, closeParen(code, open));
    const prog = (/^\s*(["'`])\s*([A-Za-z][\w.-]*)(?=[\s"'`])/.exec(args) || [])[2];
    if (!prog || !FOREIGN_PROGRAMS.has(prog) || OURS_RE.test(args)) return false;
    calls++;
  }
  return calls > 0;
}

/**
 * 한 시험이 «종료코드만 보는» 것인가. 순수.
 * @param {string} body test(...) 블록 전문
 * @returns {boolean}
 */
function isExitOnly(body) {
  if (WAIVER_RE.test(body)) return false;                 // 사람이 검토한 예외
  if (!SPAWN_RE.test(body) || !OURS_RE.test(body)) return false; // 우리 훅·도구를 안 띄우면 대상 아님
  if (spawnsOnlyForeignPrograms(body)) return false;      // 띄우는 건 git 같은 남의 프로그램뿐 — tools/ 는 require 경로
  if (!EXIT_RE.test(body)) return false;                  // 종료코드를 안 보면 대상 아님
  return !REASON_RE.test(body);                           // 사유를 한 번도 안 보면 검출
}

/**
 * 테스트 폴더를 훑어 검출 목록을 만든다(I/O).
 * @param {string} repoRoot @returns {Array<{file:string, line:number, title:string}>}
 */
function scan(repoRoot) {
  const dir = path.join(repoRoot, "tests");
  if (!fs.existsSync(dir)) return [];
  const hits = [];
  const walk = (d) => {
    for (const e of fs.readdirSync(d, { withFileTypes: true })) {
      const p = path.join(d, e.name);
      if (e.isDirectory()) { walk(p); continue; }
      if (!/\.(test|smoke)\.(js|mjs)$/.test(e.name)) continue;
      const src = fs.readFileSync(p, "utf8");
      for (const b of testBlocks(src)) {
        if (isExitOnly(b.body)) hits.push({ file: path.relative(repoRoot, p), line: b.line, title: b.title });
      }
    }
  };
  walk(dir);
  return hits;
}

/** 천장 읽기 — 없으면 null(게이트 미성립). @returns {{ceiling:number, why:string}|null} */
function readCeiling(repoRoot) {
  try { return JSON.parse(fs.readFileSync(path.join(repoRoot, CEILING_REL), "utf8")); } catch (_) { return null; }
}

function main() {
  const root = path.resolve(process.env.CLAUDE_PROJECT_DIR || path.join(__dirname, ".."));
  const hits = scan(root);
  const listOnly = process.argv.includes("--list");
  const update = process.argv.includes("--update");

  if (listOnly || hits.length) {
    for (const h of hits) console.log(`  · ${h.file}:${h.line} — ${h.title}`);
  }
  if (listOnly) { console.log(`검출 ${hits.length}건`); process.exitCode = 0; return; }

  if (update) {
    const prev = readCeiling(root);
    const stamp = process.env.DEVKIT_TODAY || "";  // 날짜는 주입 가능(테스트 재현성)
    const next = {
      ceiling: hits.length,
      why: `재동결${stamp ? ` ${stamp}` : ""} — 검출 ${hits.length}건. 올리는 건 완화다: 사유 없이 올리지 말 것.`,
      history: [...(prev ? [{ ceiling: prev.ceiling, why: prev.why }] : []), ...((prev && prev.history) || [])],
    };
    fs.mkdirSync(path.join(root, "docs", "eval"), { recursive: true });
    fs.writeFileSync(path.join(root, CEILING_REL), JSON.stringify(next, null, 2) + "\n");
    console.log(`천장 재동결 → ${hits.length}`);
    process.exitCode = 0; return;
  }

  const ceil = readCeiling(root);
  if (!ceil || typeof ceil.ceiling !== "number") {
    console.error(`✖ 천장 파일이 없습니다(${CEILING_REL}) — 게이트가 성립하지 않습니다. --update 로 동결하세요.`);
    process.exitCode = 1; return;
  }
  if (hits.length > ceil.ceiling) {
    console.error(`\n✖ 종료코드만 보는 시험이 ${ceil.ceiling} → ${hits.length} 로 **늘었다**.`);
    console.error("  게이트를 재는 시험은 exit 코드가 아니라 **막힌 사유 문자열**을 단언하세요 —");
    console.error("  코드만 보면 「막히긴 했는데 *다른 이유로* 막힌」 경우가 통과로 보입니다(실사고 2026-08-14 · 네 번).");
    console.error("  정말 코드만 재는 게 맞으면 그 시험에 `devkit:exit-only-ok <사유>` 주석 한 줄(diff 에 남아 사람이 검토).");
    process.exitCode = 1; return;
  }
  console.log(`✓ 종료코드만 보는 시험 ${hits.length}건 — 천장 ${ceil.ceiling} 이내`);
}

if (require.main === module) main();

module.exports = { testBlocks, maskCode, closeParen, isExitOnly, scan, readCeiling, CEILING_REL };
