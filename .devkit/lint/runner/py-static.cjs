"use strict";
/**
 * 파이썬 정적 분석(kind static · feature lint-auto-install 3단계 · 제안 lint-arch-auto-install-and-py-types 수용 9~12) —
 * 바뀐 .py 의 복잡도·냄새를 ruff 규칙 묶음(C90·PL)으로 검사. Kotlin 의 detekt 자리(사람 결정 2026-11-30 «새 의존성 없는 ruff 묶음»).
 *
 * 규칙·기준: C901(분기 복잡도 10) · PLR0911(반환문 6) · PLR0912(분기 12) · PLR0913(인자 5) · PLR0915(문장 50) — ruff 기본값을 명시해 고정.
 *   레포 설정과 섞지 않음: `--isolated` + 인라인 `--config` 라 레포 pyproject 의 select·ignore·한계값이 이 판정을 흔들지 못함(실측 ruff 0.17.0 ·
 *   `--config <파일>` 은 `--isolated` 와 못 섞고 파일 방식은 레포 설정을 덮어 같은 효과라 인라인 방식이 더 짧음). 대신 레포의 per-file-ignores·extend-exclude 도 안 읽음 —
 *   제외하고 싶은 파일·함수는 기준선에 올리거나 줄 끄기(`# noqa: C901`)로.
 * 파일 내용은 stdin 으로(스테이징 내용 그대로 · 규칙이 파일 하나 안에서만 판정이라 임시 사본 불필요).
 * 기준선: config/ruff/static-baseline.json(static-baseline.cjs 가 개수·크기까지 셈 — ruff 에 기준선 기능이 없음) · `--create-baseline` 이 프로젝트마다 한 번 만듦.
 *   **기준선이 있는 프로젝트에서만 판정** — 기준선 없이 켜면 오래된 레포의 거의 모든 커밋이 막힘(Kotlin 실측 158/165) · 설치 PR 이 기준선을 만드는 순간부터 켜짐(없으면 lint-guide 가 «빠짐»).
 * 증명(ran): 구문 오류 파일(판정 못 함 — ruff 린트가 따로 막음)·끄는 주석(`noqa`·`ruff:`)이 실제로 규칙을 끈 파일은 증명 없음.
 * ruff 를 못 찾으면 말 없음 — 린트(lintRuff)가 이미 «ruff» missing 을 내서 같은 말을 두 번 하지 않음.
 */
const path = require("path");
const { spawnSync } = require("child_process");
const B = require("./static-baseline.cjs");

const BASELINE = "config/ruff/static-baseline.json";
const PROJECT_MARKERS = [BASELINE, "pyproject.toml", "ruff.toml", ".ruff.toml"];
const SELECT = "C901,PLR0911,PLR0912,PLR0913,PLR0915";
const LIMITS = ["lint.mccabe.max-complexity=10", "lint.pylint.max-returns=6", "lint.pylint.max-branches=12", "lint.pylint.max-args=5", "lint.pylint.max-statements=50"];
const BASE_ARGS = ["check", "--isolated", "--no-fix", "--select", SELECT, ...LIMITS.flatMap((l) => ["--config", l]), "--output-format", "json"];
const CHUNK = 400; // 기준선 만들 때 한 번에 줄 파일 수(인자 길이 상한 안쪽)

const parse = (t) => { try { const v = JSON.parse(t); return Array.isArray(v) ? v : null; } catch { return null; } };
const syntaxBroken = (items) => items.some((x) => x && (x.code === "invalid-syntax" || !x.code));

/** ruff 한 번 — { items } | { error }. extra = 추가 인자 · stdinName 이 있으면 stdin 으로. */
function ruffRun(ruff, cwd, extra, stdinName, text, files) {
  const args = [...BASE_ARGS, ...extra, ...(stdinName ? ["--stdin-filename", stdinName, "-"] : ["--", ...files])];
  const r = spawnSync(ruff, args, { cwd, input: stdinName ? text : undefined, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
  if (r.error) return { error: `실행 실패(${r.error.code || r.error.message})` };
  if (r.status !== 0 && r.status !== 1) return { error: `exit ${r.status}` };
  const items = parse(r.stdout);
  return items ? { items } : { error: "결과를 못 읽음" };
}

/** 프로젝트 폴더 안 상대 경로. */
const inProject = (dir, rel) => path.posix.relative(dir || ".", rel);

/**
 * 판정 — files 는 python 만 · 결과는 entries 에(run.cjs judgeFiles 가 부름).
 * @param {{proof:boolean, staged?:boolean}} mode proof = 증거 기록(편집 직후는 false) · staged = 커밋 훅(기준선을 스테이징 내용으로 읽음)
 */
function staticPy(root, files, entries, mode, ruff) {
  if (!ruff) return;
  const budgets = new Map();
  for (const f of files) {
    const e = entries[f.rel];
    const dir = B.projectDirOf(root, f.rel, PROJECT_MARKERS);
    if (!budgets.has(dir)) budgets.set(dir, B.readBaseline(root, path.posix.join(dir, BASELINE), BASELINE, !!mode.staged));
    const budget = budgets.get(dir);
    if (!budget) continue; // 기준선이 있는 프로젝트만 켜짐 — 설치 PR 이 기준선을 만들면 시작(그 전엔 lint-guide 가 «빠짐»으로 알림)
    if (budget.error) { e.passed = false; e.error = budget.error; continue; }
    const abs = path.join(root, f.rel);
    const res = ruffRun(ruff, root, [], abs, f.text);
    if (res.error) { e.passed = false; e.error = `ruff static ${res.error}`; continue; }
    if (syntaxBroken(res.items)) continue; // 구문 오류 — 린트가 막음 · 정적 분석은 판정 못 함(증명 없음)
    const mine = res.items.map((x) => ({ path: inProject(dir, f.rel), rule: x.code, message: x.message, line: (x.location && x.location.row) || null, endLine: (x.end_location && x.end_location.row) || undefined }));
    const fresh = B.newViolations(mine, budget);
    if (fresh.length) {
      e.passed = false;
      for (const x of fresh) e.violations.push({ tool: "static", rule: `ruff:${x.rule}`, line: x.line, endLine: x.endLine, message: x.message });
      continue;
    }
    if (mode.proof && !suppressedHere(ruff, root, abs, f.text, res.items)) e.ran.push({ kind: "static", rule: "ruff-static", baseline: true });
  }
}

/** 끄는 주석이 이 규칙을 실제로 껐나 — 주석이 없으면 아니오 · 있으면 `--ignore-noqa` 실행이 더 많은 결과를 내면 예(판정 못 하면 예 = 증명 안 함). */
function suppressedHere(ruff, root, abs, text, items) {
  if (!/noqa|ruff:/i.test(text)) return false;
  const strict = ruffRun(ruff, root, ["--ignore-noqa"], abs, text);
  return strict.error ? true : strict.items.length > items.length;
}

/**
 * `run.cjs --create-baseline <폴더>` 의 파이썬 정적 분석 몫 — 프로젝트마다 지금 위반을 config/ruff/static-baseline.json 에 한 번 만듦(있으면 안 덮음).
 * 프로젝트 = 판정과 같은 규칙 + 사람이 준 폴더 자신(하위 프로젝트 위반은 그 프로젝트 기준선 몫).
 * @returns {{lines:string[], errors:string[]}}
 */
function createStaticBaseline(root, dir, knownPy, ruff) {
  const deeper = (a, b) => (a.length >= b.length ? a : b);
  const projOf = (rel) => deeper(B.projectDirOf(root, rel, PROJECT_MARKERS), dir);
  const byDir = new Map();
  for (const rel of knownPy) byDir.set(projOf(rel), [...(byDir.get(projOf(rel)) || []), rel]);
  const lines = [], errors = [];
  for (const [d, rels] of [...byDir].sort((a, b) => a[0].localeCompare(b[0]))) {
    const target = path.posix.join(d, BASELINE);
    if (B.exists(path.join(root, target))) { lines.push(`  - ${target} 이미 있음 — 그대로 둠(다시 만들려면 지우고 다시 실행)`); continue; }
    if (!ruff) { errors.push(`  - ruff: 없음(${target})`); continue; }
    const found = [];
    let failed = null;
    for (let i = 0; i < rels.length && !failed; i += CHUNK) {
      const abs = rels.slice(i, i + CHUNK).map((r) => path.join(root, r));
      const res = ruffRun(ruff, root, [], null, null, abs);
      if (res.error) { failed = res.error; break; }
      for (const x of res.items) {
        if (!x.code || x.code === "invalid-syntax") continue;
        const rel = path.relative(root, x.filename).split(path.sep).join("/");
        found.push({ path: inProject(d, rel), rule: x.code, message: x.message });
      }
    }
    if (failed) { errors.push(`  - ruff static: ${failed}(${target})`); continue; }
    const made = B.writeNewBaseline(path.join(root, target), "ruff-static", found);
    if (made.error) errors.push(`  - ruff static: ${made.error}(${target})`);
    else lines.push(`  - ${target} 만듦(기존 위반 ${made.count}건)`);
  }
  return { lines, errors };
}

module.exports = { staticPy, createStaticBaseline, BASELINE, SELECT, LIMITS };
