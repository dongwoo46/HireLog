"use strict";
/**
 * 노드(JS·TS) 정적 분석(kind static · feature lint-auto-install 3단계 · 제안 lint-arch-auto-install-and-py-types 수용 9~12) —
 * 바뀐 파일의 복잡도·깊이·함수 길이를 eslint 내장 규칙으로 검사(사람 결정 2026-11-30 «새 플러그인 없는 eslint 내장 규칙»).
 *
 * 규칙·기준: complexity(10) · max-depth(4) · max-lines-per-function(80 · 빈 줄·주석 제외) — 레포 설정 뒤에 얹어(overrideConfig) 레포가 같은 규칙을 느슨히
 *   켜 놨어도 이 기준이 이김. 결과는 이 세 규칙 것만 취급(레포의 다른 규칙 결과는 린트(lintJs) 몫).
 * 기준선: config/eslint/static-baseline.json(static-baseline.cjs 가 개수·크기까지 셈 — eslint 에 기준선 기능이 없음 · 일괄 억제 파일은 개수를 안 셈) ·
 *   `--create-baseline` 이 프로젝트(package.json 폴더)마다 한 번 만듦. **기준선이 있는 프로젝트에서만 판정**(py-static 과 같은 이유 — 기준선 없이 켜면 기존 위반으로 커밋이 막힘).
 * 증명(ran): 끄는 주석(eslint-disable·인라인 설정)이 실제로 규칙을 끈 파일 · 구문 오류 파일 · 옛 설정(eslintrc) 레포는 증명 없음(옛 설정은 덮어쓰기 꼴이 달라 판정도 안 함).
 * eslint 를 못 찾거나 설정이 없으면 말 없음 — 린트(lintJs)가 이미 «eslint»·«eslint-config» missing 을 냄.
 */
const path = require("path");
const B = require("./static-baseline.cjs");

const BASELINE = "config/eslint/static-baseline.json";
const PROJECT_MARKERS = [BASELINE, "package.json"];
const RULES = {
  complexity: [2, { max: 10 }],
  "max-depth": [2, { max: 4 }],
  "max-lines-per-function": [2, { max: 80, skipBlankLines: true, skipComments: true }],
};
const OURS = new Set(Object.keys(RULES));
// 덮어쓰기가 모든 JS 계열 파일에 걸리게 — `files` 가 없으면 ESLint 9 는 .js 계열에만 적용(run.cjs OVERRIDE_FILES 와 같은 이유)
const FILES = ["**/*.js", "**/*.cjs", "**/*.mjs", "**/*.jsx", "**/*.ts", "**/*.tsx", "**/*.mts", "**/*.cts"];

const overrideOf = () => [{ files: FILES, rules: RULES }];
const inProject = (dir, rel) => path.posix.relative(dir || ".", rel);

/** 한 파일 판정 — { items:[{rule,message,line}], fatal } · 우리 세 규칙의 error 결과만. */
async function lintOne(eslint, abs, text) {
  const [res] = await eslint.lintText(text, { filePath: abs });
  const msgs = (res && res.messages) || [];
  return { fatal: msgs.some((m) => m.fatal), items: msgs.filter((m) => OURS.has(m.ruleId) && m.severity === 2).map((m) => ({ rule: m.ruleId, message: m.message || "", line: m.line || null, endLine: m.endLine || undefined })) };
}

/** 끄는 주석이 규칙을 실제로 껐나 — 주석이 없으면 아니오 · 있으면 주석 무시 실행이 더 많이 내면 예(인스턴스는 폴더당 한 번 — 설정·플러그인 적재가 파일 수만큼 반복되지 않게 · 리뷰 R1-04). */
async function suppressedHere(eng, dir, abs, text, count) {
  if (!/eslint/.test(text)) return false;
  try {
    if (!eng.strict) eng.strict = new eng.ESLint({ cwd: dir, allowInlineConfig: false, overrideConfig: overrideOf() });
    return (await lintOne(eng.strict, abs, text)).items.length > count;
  } catch { return true; } // 판정 못 하면 증명 안 함
}

/**
 * 판정 — files 는 js 계열만 · 결과는 entries 에(run.cjs judgeFiles 가 부름).
 * @param {{proof:boolean, staged?:boolean}} mode staged = 커밋 훅(기준선을 스테이징 내용으로 읽음) @param {{configDirOf:Function, loadESLint:Function}} h run.cjs 가 넘기는 린트와 같은 설정 폴더·ESLint 불러오기
 */
async function staticJs(root, files, entries, mode, h) {
  const budgets = new Map();
  const engines = new Map();
  for (const f of files) {
    const e = entries[f.rel];
    if (e.ignored || e.error || e.missing.some((m) => m === "eslint" || m === "eslint-config")) continue; // 린트가 이미 말했거나 린트 대상 아님
    const abs = path.join(root, f.rel);
    const cfgDir = h.configDirOf(root, abs);
    if (!cfgDir) continue;
    if (!engines.has(cfgDir)) engines.set(cfgDir, await h.loadESLint(cfgDir));
    const eng = engines.get(cfgDir);
    if (!eng || eng.error || eng.absent || !eng.flat) continue; // eslint 없음·불러오기 실패(린트가 말함)·옛 설정 레포는 판정 안 함
    if (!eng.static) eng.static = new eng.ESLint({ cwd: cfgDir, overrideConfig: overrideOf() });
    const dir = B.projectDirOf(root, f.rel, PROJECT_MARKERS);
    if (!budgets.has(dir)) budgets.set(dir, B.readBaseline(root, path.posix.join(dir, BASELINE), BASELINE, !!mode.staged));
    const budget = budgets.get(dir);
    if (!budget) continue; // 기준선이 있는 프로젝트만 켜짐 — 설치 PR 이 기준선을 만들면 시작(그 전엔 lint-guide 가 «빠짐»으로 알림)
    if (budget.error) { e.passed = false; e.error = budget.error; continue; }
    let one;
    try { if (await eng.static.isPathIgnored(abs)) continue; one = await lintOne(eng.static, abs, f.text); }
    catch (err) { e.passed = false; e.error = `eslint static ${String((err && err.message) || err).split("\n")[0]}`; continue; }
    if (one.fatal) continue; // 구문 오류 — 린트가 막음
    const fresh = B.newViolations(one.items.map((x) => ({ ...x, path: inProject(dir, f.rel) })), budget);
    if (fresh.length) {
      e.passed = false;
      for (const x of fresh) e.violations.push({ tool: "static", rule: `eslint:${x.rule}`, line: x.line, endLine: x.endLine, message: x.message });
      continue;
    }
    if (mode.proof && !(await suppressedHere(eng, cfgDir, abs, f.text, one.items.length))) e.ran.push({ kind: "static", rule: "eslint-static", baseline: true });
  }
}

/**
 * `run.cjs --create-baseline <폴더>` 의 노드 정적 분석 몫 — 프로젝트마다 지금 위반을 config/eslint/static-baseline.json 에 한 번 만듦(있으면 안 덮음).
 * @param {string[]} knownJs git 이 아는 JS 계열 파일(레포 기준) @returns {Promise<{lines:string[], errors:string[]}>}
 */
async function createStaticBaseline(root, dir, knownJs, h) {
  const fs = require("fs");
  const deeper = (a, b) => (a.length >= b.length ? a : b);
  const projOf = (rel) => deeper(B.projectDirOf(root, rel, PROJECT_MARKERS), dir);
  const byDir = new Map();
  for (const rel of knownJs) byDir.set(projOf(rel), [...(byDir.get(projOf(rel)) || []), rel]);
  const lines = [], errors = [];
  const engines = new Map();
  for (const [d, rels] of [...byDir].sort((a, b) => a[0].localeCompare(b[0]))) {
    const target = path.posix.join(d, BASELINE);
    if (B.exists(path.join(root, target))) { lines.push(`  - ${target} 이미 있음 — 그대로 둠(다시 만들려면 지우고 다시 실행)`); continue; }
    const found = [];
    let failed = null, skipped = 0;
    for (const rel of rels) {
      const abs = path.join(root, rel);
      const cfgDir = h.configDirOf(root, abs);
      // 설정이 없거나 옛 설정이면 그 파일의 위반을 못 재어 «위반 0건» 기준선이 생김 → 나중에 설정을 깔면 기존 위반이 새 위반이 되어 커밋이 막힘(리뷰 R1-02 · 실패를 값으로 바꾸지 않음)
      if (!cfgDir) { failed = `eslint 설정 없음(${rel}) — eslint.config.js 를 먼저 깔고 다시`; break; }
      if (!engines.has(cfgDir)) engines.set(cfgDir, await h.loadESLint(cfgDir));
      const eng = engines.get(cfgDir);
      if (!eng || eng.error || eng.absent) { failed = `eslint 없음 또는 불러오기 실패(${cfgDir})`; break; }
      if (!eng.flat) { failed = `옛 설정(eslintrc)이라 판정 안 함(${rel}) — flat 설정(eslint.config.js)으로 옮긴 뒤 다시`; break; }
      if (!eng.static) eng.static = new eng.ESLint({ cwd: cfgDir, overrideConfig: overrideOf() });
      try {
        if (await eng.static.isPathIgnored(abs)) { skipped += 1; continue; }
        const one = await lintOne(eng.static, abs, fs.readFileSync(abs, "utf8"));
        if (one.fatal) { skipped += 1; continue; }
        for (const x of one.items) found.push({ ...x, path: inProject(d, rel) });
      } catch (err) { failed = String((err && err.message) || err).split("\n")[0]; break; }
    }
    if (failed) { errors.push(`  - eslint static: ${failed}(${target})`); continue; }
    const made = B.writeNewBaseline(path.join(root, target), "eslint-static", found);
    if (made.error) errors.push(`  - eslint static: ${made.error}(${target})`);
    else lines.push(`  - ${target} 만듦(기존 위반 ${made.count}건${skipped ? ` · eslint 무시 대상·구문 오류로 건너뜀 ${skipped}개` : ""})`);
  }
  return { lines, errors };
}

module.exports = { staticJs, createStaticBaseline, BASELINE, RULES };
