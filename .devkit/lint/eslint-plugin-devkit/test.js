#!/usr/bin/env node
"use strict";
// devkit:test-exempt 이 파일이 규칙 발화 시험 실행기 — selectorCases 는 cases/selectors.json 10사례를 ESLint 9.39.4 로 돌려 통과(#1722 리뷰)
/**
 * 커스텀 규칙 발화 시험 — cases/<규칙>.json 의 통과·실패 예를 «레포에 설치된» ESLint 의 RuleTester 로 돌림.
 * devkit 은 의존성 0 유지(사람 결정 2026-10-14 «린터는 소비 레포에서만») — 그래서 ESLint 를 쓰는 레포 CI 가 이것을 돌림.
 * 사용(소비 레포 루트): node .devkit/lint/eslint-plugin-devkit/test.js
 * ESLint 9 미만이거나 못 찾으면 실패(exit 2) — 조용히 건너뛰면 거짓 초록.
 * 사례에 "ts": true 가 있으면 레포의 @typescript-eslint/parser 로 돌림(타입 전용 import 등) — 파서가 없으면 그 규칙 실패.
 */
const fs = require("fs");
const path = require("path");

function loadEslint(cwd) {
  try { return require(require.resolve("eslint", { paths: [cwd] })); } catch (_) { return null; }
}

/** 설치된 eslint 의 주 버전(못 읽으면 null) — RuleTester 는 8 에도 있어 그것만으로는 flat config(9+) 를 못 가림(#1574 리뷰). */
function eslintMajor(cwd) {
  try { return Number(String(require(require.resolve("eslint/package.json", { paths: [cwd] })).version).split(".")[0]); } catch (_) { return null; }
}

function loadTsParser(cwd) {
  try { return require(require.resolve("@typescript-eslint/parser", { paths: [cwd] })); } catch (_) { return null; }
}

const BASE = { ecmaVersion: "latest", sourceType: "module", parserOptions: { ecmaFeatures: { jsx: true } } };

/** 사례 하나를 RuleTester 꼴로 — ts 표시는 파서로 바꿈(순수 · 파서가 없으면 throw). */
function toCase(c, tsParser) {
  if (typeof c === "string" || !c.ts) return c;
  if (!tsParser) throw new Error("사례가 TypeScript 파서를 요구하는데 @typescript-eslint/parser 를 찾지 못했습니다");
  const { ts, ...rest } = c; // eslint-disable-line no-unused-vars
  return { ...rest, languageOptions: { ...BASE, parser: tsParser } };
}

function main() {
  const cwd = process.cwd();
  const eslint = loadEslint(cwd);
  const major = eslintMajor(cwd);
  if (!eslint || !eslint.RuleTester || !(major >= 9)) {
    console.error(`✖ 이 레포에서 eslint 9 이상을 찾지 못했습니다(찾은 주 버전: ${major === null ? "없음" : major}) — 커스텀 규칙 시험을 건너뛰지 않고 실패합니다.`);
    return 2;
  }
  const tsParser = loadTsParser(cwd);
  const { rules } = require("./index.js");
  const tester = new eslint.RuleTester({ languageOptions: BASE });
  let failed = 0;
  for (const name of Object.keys(rules).sort()) {
    const file = path.join(__dirname, "cases", `${name}.json`);
    const cases = JSON.parse(fs.readFileSync(file, "utf8"));
    try {
      tester.run(name, rules[name], { valid: cases.valid.map((c) => toCase(c, tsParser)), invalid: cases.invalid.map((c) => toCase(c, tsParser)) });
      console.log(`✓ ${name} — 통과 ${cases.valid.length} · 실패 ${cases.invalid.length}`);
    } catch (e) {
      failed++;
      console.error(`✖ ${name} — ${String(e.message).split("\n")[0]}`);
    }
  }
  return failed ? 1 : 0;
}

/** options.json 선택자 발화 — cases/selectors.json 의 조항별 { code: 보고 수 } 를 레포 ESLint Linter 로(커밋된 시험 · #1722 리뷰). @returns {number} 실패 수 */
function selectorCases(eslint) {
  const file = path.join(__dirname, "cases", "selectors.json");
  const options = JSON.parse(fs.readFileSync(path.join(__dirname, "..", "eslint", "options.json"), "utf8"));
  const cases = JSON.parse(fs.readFileSync(file, "utf8"));
  const linter = new eslint.Linter();
  let failed = 0;
  for (const [clause, codes] of Object.entries(cases).filter(([k]) => !k.startsWith("_"))) {
    const sel = options[clause] && options[clause]["no-restricted-syntax"];
    if (!sel) { failed++; console.error(`✖ 선택자 ${clause} — options.json 에 no-restricted-syntax 가 없음`); continue; }
    // 파싱 실패(fatal)는 실패 — 보고 1건으로 세면 «기대 1» 사례가 거짓 통과(#1722 재리뷰)
    const bad = Object.entries(codes).filter(([code, want]) => {
      const msgs = linter.verify(code, { languageOptions: BASE, rules: { "no-restricted-syntax": ["error", ...sel] } });
      return msgs.some((x) => x.fatal) || msgs.length !== want;
    });
    if (bad.length) { failed++; console.error(`✖ 선택자 ${clause} — ${bad.map(([c]) => c).join(" · ")}`); }
    else console.log(`✓ 선택자 ${clause} — ${Object.keys(codes).length}사례`);
  }
  return failed;
}

// devkit:test-exempt optionSchemaCases·fatal 판정은 이 실행기 자체 — dependencies 를 지우면 1 로 실패함을 ESLint 9.39.4 로 확인
/** 옵션 꼴 거부 — log-message-literal 의 멤버 옵션은 짝(objects·methods) · 하나만 주면 설정 오류여야(조용히 꺼짐 방지 · #1722 재리뷰). @returns {number} */
function optionSchemaCases(eslint) {
  const linter = new eslint.Linter({ configType: "flat" });
  const { rules } = require("./index.js");
  const run = (opt) => { try { linter.verify("x();", { plugins: { devkit: { rules } }, rules: { "devkit/log-message-literal": ["warn", opt] } }); return null; } catch (e) { return String(e && e.message); } };
  // devkit:test-exempt 대조군·거부 2사례는 ESLint 9.39.4 로 이 실행기에서 통과 확인(#1730 리뷰)
  // 대조군 — 짝이 맞으면 안 던져야(규칙 못 찾음·스키마 깨짐 같은 다른 오류를 «거부»로 세지 않게 · #1730 리뷰)
  const control = run({ objects: ["Logger"], methods: "^error$" });
  if (control) { console.error(`✖ 옵션 꼴 log-message-literal — 짝 맞는 옵션도 던짐: ${control.split("\n")[0]}`); return 1; }
  const lone = [{ objects: ["Logger"] }, { methods: "^error$" }];
  const bad = lone.filter((opt) => run(opt) === null);
  if (bad.length) console.error(`✖ 옵션 꼴 log-message-literal — 짝 없는 멤버 옵션을 받음: ${JSON.stringify(bad)}`);
  else console.log("✓ 옵션 꼴 log-message-literal — 짝 없는 멤버 옵션 거부 2사례 · 짝 맞는 대조군 통과");
  return bad.length ? 1 : 0;
}

if (require.main === module) {
  const code = main();
  const eslint = loadEslint(process.cwd());
  if (code === 2) process.exitCode = 2;
  else { const sel = eslint && eslint.Linter ? selectorCases(eslint) + optionSchemaCases(eslint) : 1; process.exitCode = code || sel ? 1 : 0; } // 규칙 사례가 실패해도 선택자·옵션 사례는 돎
}
module.exports = { main, loadEslint, eslintMajor, toCase, selectorCases, optionSchemaCases };
