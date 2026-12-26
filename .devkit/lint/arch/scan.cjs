#!/usr/bin/env node
"use strict";
/**
 * devkit arch scan — 레포 전체 파일을 구조 선언으로 판정하고 커밋된 기준선과 대조(설계서 §4.2 `scan` · 계획 결정 10 · 조항 AR7).
 *
 * 왜: 커밋 판정(staged.cjs)은 바뀐 파일만 봐서 파일 이동·선언 변경·간접 의존으로 생긴 위반을 못 잡음(D8) —
 *   CI 는 전체를 재고, 기존 위반은 기준선에 두어 큰 리팩터링 없이 검사를 켬(제안 DD18).
 * 판정 = 커밋 판정과 한 벌(staged.factsOf · buildGraph) · 읽는 자리 = git 인덱스(CI 에선 HEAD 와 같음) · 기준선 = 작업트리 파일.
 * 기준선 키 = 규칙 · 종류 · 파일 · 대상(줄 번호 뺌 — import 줄 이동은 같은 위반).
 *   순환 = 강결합 묶음 안 실행 간선마다 한 줄 — 고리를 일부 풀어도 새 키가 안 생김(묶음 이름을 키로 쓰면 개선이 새 위반이 됨) · 두 끝이 아직 한 묶음인 줄은 그 간선이 없어져도 남음.
 *   예외 주석(이유 있음) 간선은 보고 그래프에서 뺌 · 이유 없는 주석은 AR4.
 *   새 순환 = 기준선에 없는 순환 간선 전부(키 대조 · 사람 결정 2026-11-16) — 커밋 판정의 «따로였던 두 파일이 한 묶음» 보다 엄함:
 *     이미 있는 묶음 안에 import 를 더하면 커밋 초록·CI 빨강(알려진 한계 · 풀이 = 그 import 줄에 «devkit-arch: allow <이유>» · 실패 출력이 이를 안내).
 *     같은 PR 안에서 예외 주석으로 만든 고리도 같음 — 커밋 판정은 직전 커밋 그래프(그 고리가 이미 한 묶음), CI 는 키 대조라 두 판정의 «옛 그래프» 는 같지 않음(재리뷰 2회차 R2-05).
 *     옛 묶음 면제는 회차마다 다른 쪽에 구멍을 내(예외 지우기 · 선언 변경 · 우회 머지 · 닻 소실 — 재리뷰 1~4회차) 후속 PR 에서 다시 설계.
 *   이름 바꿈 = git 이 감지한 만큼(base 또는 HEAD → 인덱스) 기준선 키 경로를 옮겨 대조 · 옮긴 키는 늘림 아님 ·
 *     `--baseline` 은 옮길 키가 있으면 실패하고 같은 PR 에서 `--update-baseline` 으로 쓰라고 안내(다음 PR 의 base 엔 감지할 이름 바꿈이 없음 · 재리뷰 1회차 RR-02).
 * 고쳐진 위반이 기준선에 남으면 `--baseline` 실패(같은 PR 에서 내림 · 리뷰 S-05) · 판정 도중 못 읽는 상태는 exit 2(위반 exit 1 과 가름 · S-04 · 측정 기록에도 error 로 남김) · 소스 0개 선언 루트는 형식 오류(S-08).
 * 고칠 길 없는 빨강은 만들지 않되 열린 구멍도 만들지 않음: 소스가 상한을 넘어 순환을 못 재면 알림만(R2-06) · base 의 기준선이 형식 오류면 base 트리를 직접 판정한 위반 목록과 대조
 *   (이 PR 이 기준선을 고치는 중일 수 있음 · S-20 · 건너뛰면 새 순환을 줄과 함께 넣어도 통과 — 리뷰 C-01) · base 선언을 못 쓰면(형식 오류 · 선언 루트 아래 소스 0개)
 *   그래도 base 자신의 선언 범위로 base 트리를 잼(형식 오류는 «선언 없음» — 지금 인덱스의 선언으로 재면 선언을 넓혀 기존 순환을 드러낸 PR 이 그 줄을 기준선에 넣어 통과 · 리뷰 fca1947a5372 · fffb10c5f03a) ·
 *   그래도 base 트리를 못 재면(git 이 못 읽음) 건너뛰지 않고 막음 · base 기준선 파일이 «정말 없음» 과 «트리를 못 읽음» 도 가름(못 읽으면 막음 · 리뷰 e21b521d2c61) · base·지금 둘 다 순환을 못 재면 순환 줄만 늘림에서 빼고 알림(재리뷰 CB-01).
 * 기준선은 줄이기만: `--update-baseline` 은 고쳐진 줄만 지우고 새 위반은 안 넣음 · 파일이 없으면 만들지 않음(처음 채우기는 arch-check.js init 몫 · 사람 결정 2026-11-16).
 *   `--baseline-ref <rev>` = 그 커밋의 기준선보다 늘었으면 실패(CI 에서 PR 이 손으로 늘린 기준선 거부) · 이름 바꿈도 그 커밋 기준 · `--update-baseline` 과 함께 쓸 수 있음.
 * 자립 모듈 — lint-sync 가 소비 레포 .devkit/lint/arch/ 로 복사 · CI 는 `node .devkit/lint/arch/scan.cjs --baseline`(templates/ci/arch-scan.yml).
 * 시험 tests/arch-scan.test.js · tests/arch-scan-followups.test.js · tests/arch-scan-template.test.js
 */
const fs = require("fs");
const path = require("path");
const D = require("./decl.cjs");
const R = require("./resolve.cjs");
const S = require("./staged.cjs");

const BASELINE_REL = "rules/architecture-baseline.json";
const KEY_FIELDS = ["rule", "kind", "file", "target"];

const keyOf = (v) => KEY_FIELDS.map((k) => v[k]).join("|");
const kindOf = (f) => (f.rule === "AR6" ? "module" : f.rule === "AR0" ? "entry" : String(f.target).startsWith("ext:") ? "external" : "layer");

// ── 판정 ────────────────────────────────────────────────────────────────

/** 위반 후보 하나 → 예외 주석으로 가름(report 에 넣음) */
function settleOne(f, text, report) {
  const { allow, line } = S.allowAt(text, f);
  const base = { rule: f.rule, kind: f.kind, file: f.file, target: f.target, line };
  if (allow && allow.reason) report.allowed.push({ ...base, reason: allow.reason });
  else if (allow) report.violations.push({ ...base, rule: "AR4", message: `이유 없는 예외 주석 — «devkit-arch: allow <이유>» 꼴로(원래 위반 ${f.rule}: ${f.message})` });
  else report.violations.push({ ...base, message: f.message });
}

/** 묶음(2개 이상) 안 간선 → [{ file, edge }] */
function cycleEdges(adj) {
  const comp = S.sccOf(adj);
  const size = new Map();
  for (const c of comp.values()) size.set(c, (size.get(c) || 0) + 1);
  const out = [];
  for (const [file, edges] of adj) {
    if (size.get(comp.get(file)) < 2) continue;
    for (const e of edges) if (comp.get(e.to) === comp.get(file)) out.push({ file, edge: e, size: size.get(comp.get(file)) });
  }
  return out;
}

/**
 * 판정 때 낸 분석(파일 → 간선)으로 만든 순환 그래프 — staged.buildGraph 와 같은 정의(소스끼리 · 타입 전용 뺌 · 상한 넘으면 null)
 *   파일마다 analyze 를 한 번만 부르려고 buildGraph 를 다시 부르지 않음(리뷰 S-17) · 한 벌 유지는 tests/arch-scan-followups.test.js 가 대조
 */
function graphOf(sources, edgesOf) {
  if (sources.length > R.MAX_GRAPH_FILES) return null;
  const set = new Set(sources);
  return new Map(sources.map((n) => [n, edgesOf.get(n).filter((e) => S.runtimeEdge(e) && set.has(e.to))]));
}

/**
 * 순환 — 예외 주석(이유 있음) 간선은 기록하고 그래프에서 뺀 뒤 다시 묶음을 셈 · 이유 없는 주석은 AR4(커밋 판정 settle 과 같음 · 리뷰 S-06)
 * 예외 주석 판정은 순환 안 간선만, 간선마다 한 번 — 순환 밖 간선은 주석이 있어도 묶음을 안 바꾸고, 판정마다 파일 전체를 쪼개므로(리뷰 S-17)
 * 보고 줄 = 예외 판정(allowAt)이 가리킨 줄 — 층 판정(settleOne)과 같은 값(주석 없는 줄 · 이유 없는 주석 줄 · 리뷰 PR #2541 R-01)
 * report.cycleOf = 뺀 뒤 그래프의 묶음 번호(파일 → 번호) · 판정 못 하면 null(기준선 순환 줄을 고쳐진 것으로 세지 않음)
 */
function judgeCycles(tree, adj, report) {
  report.cycleOf = null;
  if (!adj) { report.notices.push(`소스 파일이 ${R.MAX_GRAPH_FILES}개를 넘어 순환 판정을 못 함 — 확인 못 함`); return; }
  const verdicts = new Map(); // 간선 → allowAt 결과(adj 와 kept 가 같은 간선 객체를 나눠 씀)
  const verdict = (file, e) => { if (!verdicts.has(e)) verdicts.set(e, S.allowAt(tree.text(file) || "", e, { runtimeOnly: true })); return verdicts.get(e); };
  const reasoned = (file, e) => { const a = verdict(file, e).allow; return a && a.reason ? a.reason : null; };
  const inCycle = cycleEdges(adj);
  const inCycleSet = new Set(inCycle.map((x) => x.edge));
  for (const { file, edge } of inCycle) {
    const reason = reasoned(file, edge);
    if (reason) report.allowed.push({ rule: "AR0", kind: "cycle", file, target: edge.to, line: verdict(file, edge).line, reason });
  }
  const kept = new Map();
  for (const [file, edges] of adj) kept.set(file, edges.filter((e) => !(inCycleSet.has(e) && reasoned(file, e))));
  report.cycleOf = S.sccOf(kept);
  for (const { file, edge, size } of cycleEdges(kept)) {
    const { allow, line } = verdict(file, edge);
    const base = { kind: "cycle", file, target: edge.to, line };
    const msg = `순환 의존 — 서로 부르는 파일 ${size}개 묶음 안 간선`;
    if (allow) report.violations.push({ ...base, rule: "AR4", message: `이유 없는 예외 주석 — «devkit-arch: allow <이유>» 꼴로(원래 위반 AR0: ${msg})` });
    else report.violations.push({ ...base, rule: "AR0", message: msg });
  }
}

/**
 * 레포 전체 판정 — which = 읽을 트리("index" 또는 커밋 rev · base 기준선이 깨졌을 때 base 트리를 직접 판정하는 길 · 리뷰 C-01)
 *   lenientDecl = true 면 그 트리 자신의 선언 범위로 재되 선언을 검증하지 않음: 형식 오류면 «선언 없음» 으로 · «선언 루트 아래 소스 0개» 검사는 건너뜀(남의 트리를 잴 뿐 선언을 검증하는 자리가 아님 · 리뷰 fca1947a5372)
 *   지금 인덱스의 선언은 쓰지 않음 — 이 PR 이 선언을 넓혀 드러낸 기존 순환이 «base 에 이미 있던 순환» 으로 읽혀 통과하던 구멍(리뷰 fffb10c5f03a)
 * @returns {{ exit: 0|1|2, state: "none"|"ok"|"error", errors: string[], violations: object[], allowed: object[], undecided: object[], notices: string[], checked: number, top?: string }}
 */
function scanRepo(cwd, which = "index", lenientDecl = false) {
  try { return scanTree(cwd, which, lenientDecl); } catch (e) { // 트리가 가리키는 git 객체를 못 읽음 등 — 빈 글로 이어 재지 않고 exit 2(리뷰 4fe243e059f2)
    // 잡는 건 git 읽기 실패(R.GitReadError)뿐 — 글 읽기가 분석 중에 끼어(tree.text) 본문을 줄일 수는 없어 종류로 좁힘 · 판정 본체의 코드 버그는 원인째 던짐(리뷰 e7959a227edd)
    if (!(e instanceof R.GitReadError)) throw e;
    return { exit: 2, state: "error", errors: [`git 을 못 읽어 확인 못 함: ${String(e.message).split("\n")[0]}`], violations: [], allowed: [], undecided: [], notices: [], checked: 0 };
  }
}

function scanTree(cwd, which, lenientDecl) {
  const report ={ exit: 0, state: "none", errors: [], violations: [], allowed: [], undecided: [], notices: [], checked: 0 };
  let top, tree;
  try {
    top = R.git(cwd, ["rev-parse", "--show-toplevel"]).toString("utf8").trim();
    tree = R.makeTree(top, R.treeFiles(top, which));
  } catch (e) {
    if (!(e instanceof R.GitReadError)) throw e;
    return { ...report, exit: 2, state: "error", errors: [`git 레포가 아니거나 git 을 못 읽음: ${String(e.message).split("\n")[0]}`] };
  }
  report.top = top;
  const parsed = D.parseDecl(tree.text(D.DECL_REL));
  if (parsed.state === "error" && lenientDecl) { parsed.state = "none"; parsed.errors = []; } // 못 읽는 선언 = 선언 없음(가장 좁은 범위 · Python 전부 + 서버 프레임워크 TS·JVM)
  if (parsed.state === "error") return { ...report, exit: 1, state: "error", errors: parsed.errors };
  const decl = parsed.state === "ok" ? parsed.decl : null;
  report.state = parsed.state;
  const sources = [...tree.files.keys()].filter((f) => R.isSource(f) && R.isBackend(tree, decl, f));
  const empty = lenientDecl ? [] : emptyRoots(decl, sources);
  if (empty.length) return { ...report, exit: 1, state: "error", errors: empty.map((r) => `선언 루트 «${r}» 아래 소스 파일이 0개 — 경로 오타면 층 규칙이 조용히 꺼짐(리뷰 S-08)`) };
  tree.prefetch(sources);
  report.indexFiles = tree.files; // 대조 단계(renameGuard)가 인덱스 목록을 다시 읽지 않게(리뷰 R2-07) · --json 에선 뺌
  const edgesOf = new Map();
  for (const rel of sources) {
    const text = tree.text(rel) || "";
    const { facts, analysis } = S.factsOf(tree, decl, rel, text);
    edgesOf.set(rel, analysis.edges);
    for (const f of facts) settleOne({ ...f, kind: kindOf(f), file: rel }, text, report);
    report.undecided.push(...analysis.undecided);
  }
  judgeCycles(tree, graphOf(sources, edgesOf), report);
  report.checked = sources.length;
  report.violations.sort((a, b) => keyOf(a).localeCompare(keyOf(b)));
  return report;
}

/** 소스 파일이 하나도 안 걸리는 선언 루트 경로들(순수) */
function emptyRoots(decl, sources) {
  if (!decl) return [];
  // 루트 소속은 D.rootOf 한 벌(«.» 최상위 표기 포함 · 리뷰 PR #2541 C-01)
  const owns = (r, f) => { const hit = D.rootOf(f, { ...decl, roots: [r] }); return !!hit && hit.root === r; };
  return decl.roots.filter((r) => !sources.some((f) => owns(r, f))).map((r) => D.normRoot(r.path));
}

// ── 기준선 ──────────────────────────────────────────────────────────────

/** 기준선 글 → { state: "none" } | { state: "error", errors } | { state: "ok", entries: object[] } */
function parseBaseline(text) {
  if (text === null || text === undefined) return { state: "none" };
  let j;
  try { j = JSON.parse(text); } catch (e) { return { state: "error", errors: [`${BASELINE_REL} 형식 오류 — JSON 이 아닙니다: ${e.message}`] }; }
  const okEntry = (v) => D.isObj(v) && KEY_FIELDS.every((k) => typeof v[k] === "string" && v[k]);
  if (!D.isObj(j) || j.version !== 1 || !Array.isArray(j.violations) || !j.violations.every(okEntry)) {
    return { state: "error", errors: [`${BASELINE_REL} 형식 오류 — { "version": 1, "violations": [{ rule, kind, file, target }] } 꼴이어야 합니다`] };
  }
  return { state: "ok", entries: j.violations };
}

/** 위반 목록 → 기준선 글(키 칸만 · 정렬 · 중복 없음) */
function baselineDoc(violations) {
  const seen = new Map();
  for (const v of violations) seen.set(keyOf(v), Object.fromEntries(KEY_FIELDS.map((k) => [k, v[k]])));
  const list = [...seen.keys()].sort().map((k) => seen.get(k));
  return JSON.stringify({ version: 1, note: "arch-check 기준선 — 기존 위반 목록. 줄이기만 함(scan --update-baseline) · 손으로 늘리지 않음(CI 가 base 와 대조해 거부)", violations: list }, null, 2) + "\n";
}

function readFileOrNull(p) {
  try { return fs.readFileSync(p, "utf8"); } catch (e) { if (e.code === "ENOENT") return null; throw e; }
}

/** 그 커밋의 기준선 글 · 커밋에 파일이 정말 없으면 null · git 이 트리를 못 읽으면 던짐(blobAt) */
function baselineAt(top, rev) {
  return blobAt(top, `${rev}:${BASELINE_REL}`);
}

/**
 * «rev:경로» 또는 «:경로»(인덱스) 글 · 파일이 정말 없으면 null · 커밋의 트리 객체를 못 읽으면 던짐(없음과 못 읽음을 가름 — 못 읽는 base 를 «기준선 없음» 으로 읽어 대조를 끄면 fail-open · 리뷰 e21b521d2c61)
 * 커밋 쪽은 경로를 ls-tree 로 나열해 가름: 비면 없음 · 트리를 못 읽으면 git 이 실패. 인덱스 쪽은 cat-file -e (존재는 exit 코드로 — git 오류문 글자·LANG 에 안 기댐 · 리뷰 S-04)
 */
function blobAt(top, spec) {
  const at = spec.indexOf(":");
  if (at > 0) {
    if (!R.git(top, ["ls-tree", "-z", spec.slice(0, at), "--", spec.slice(at + 1)]).length) return null;
  } else {
    try { R.git(top, ["cat-file", "-e", spec]); } catch (_) { return null; }
  }
  return R.git(top, ["show", spec]).toString("utf8");
}

/** 선언 글의 비교 꼴 — JSON 이면 공백·줄바꿈 차이를 지움 */
function declForm(text) {
  if (text === null) return null;
  try { return JSON.stringify(JSON.parse(text)); } catch (_) { return text; }
}

/**
 * 이 PR 이 선언을 바꿨나 — rev 와 HEAD 의 merge-base 선언 ≠ 인덱스 선언(PR diff 와 같은 범위 · base 끝만 바뀐 선언은 이 PR 변경 아님 · 리뷰 PR #2541 C-03)
 * merge-base 나 그 커밋의 선언을 못 읽으면 null(판정 못 함 → 늘림 허용 안 함)
 */
function declChangedFrom(top, rev) {
  try {
    const mb = R.git(top, ["merge-base", rev, "HEAD"]).toString("utf8").trim();
    if (!mb) return null;
    return declForm(blobAt(top, `${mb}:${D.DECL_REL}`)) !== declForm(blobAt(top, `:${D.DECL_REL}`));
  } catch (_) { return null; }
}

/** 그 커밋 → 지금 인덱스 사이 git 이 감지한 이름 바꿈(옛 → 새) · rev 를 못 읽으면 빈 Map */
function renamesFrom(top, rev) {
  const out = new Map();
  let recs;
  try { recs = R.git(top, ["diff", "--cached", "--name-status", "-z", "-M", "--diff-filter=R", rev]).toString("utf8").split("\0").filter(Boolean); } catch (_) { return out; }
  for (let i = 0; i + 2 < recs.length; i += 3) if (/^R/.test(recs[i])) out.set(recs[i + 1], recs[i + 2]);
  return out;
}

/**
 * 기준선 줄의 경로를 이름 바꿈대로 옮김(순수) — 옮긴 키는 늘림이 아님(사람 결정 2026-11-16 · 리뷰 S-03)
 *   jvm:<import 이름> 대상은 커밋 판정과 같은 이름 옮기기(staged.jvmNameMover · package 이름 바꿈 · 4-3 리뷰 C-05) · moveName 없으면 그대로
 */
const moveEntry = (ren, moveName) => (v) => ({ ...v, file: ren.get(v.file) || v.file, target: moveTarget(v.target, ren, moveName) });
const moveTarget = (t, ren, moveName) => (t.startsWith("jvm:") ? (moveName ? `jvm:${moveName(t.slice(4))}` : t) : ren.get(t) || t);

/** 그 커밋 → 지금 인덱스의 JVM import 이름 옮기기 · jvm: 대상 줄이 없거나 JVM 이름 바꿈이 없으면 null(트리를 안 읽음) */
function jvmMoverFrom(top, rev, ren, entries) {
  if (!entries.some((v) => v.target.startsWith("jvm:")) || ![...ren].some(([o, n]) => R.langOf(o) === "jvm" || R.langOf(n) === "jvm")) return null;
  return S.jvmNameMover({ renames: ren, oldTree: R.makeTree(top, R.treeFiles(top, rev)), newTree: R.makeTree(top, R.treeFiles(top, "index")) });
}

/**
 * 새 위반 · 고쳐진 줄(순수) — 키 대조: 기준선에 없는 위반은 순환 간선도 모두 새 것(사람 결정 2026-11-16 · 재리뷰 4회차 뒤)
 *   기준선 순환 줄은 두 끝이 지금도 한 묶음이면 남음(판정 못 했으면 남음) — 고리를 일부 풀어도 남은 줄은 그대로
 */
function diffBaseline(violations, entries, cycleOf) {
  const had = new Set(entries.map(keyOf));
  const now = new Set(violations.map(keyOf));
  const together = (a, b) => !cycleOf || (cycleOf.has(a) && cycleOf.has(b) && a !== b && cycleOf.get(a) === cycleOf.get(b));
  const fresh = violations.filter((v) => !had.has(keyOf(v)));
  const fixed = entries.filter((v) => (v.kind === "cycle" ? !together(v.file, v.target) : !now.has(keyOf(v))));
  return { fresh, fixed };
}

/**
 * 판정 + 기준선 대조 · 고치기
 * @param {{ baseline?: boolean, update?: boolean, baselineRef?: string }} opts
 * @returns 판정 보고 + { fresh, fixed, grown }
 */
function check(cwd, opts = {}) {
  const r = { ...scanRepo(cwd), fresh: [], fixed: [], grown: [] };
  if (r.exit !== 0 || !(opts.baseline || opts.update)) return r;
  const file = path.join(r.top, BASELINE_REL);
  const b = parseBaseline(readFileOrNull(file));
  if (b.state === "none") return { ...r, exit: 1, errors: [`${BASELINE_REL} 없음 — 처음 채우기는 arch-check.js init 몫(scan 은 기준선을 만들지 않음)`] };
  if (b.state === "error") return { ...r, exit: 1, errors: b.errors };
  const ref = opts.baselineRef || "HEAD";
  if (opts.baselineRef) {
    try { R.git(r.top, ["rev-parse", "--verify", "-q", `${ref}^{commit}`]); } catch (_) { return { ...r, exit: 1, errors: [`--baseline-ref 커밋을 못 읽음(${ref}) — 이름 바꿈·늘림·새 순환 대조 확인 못 함`] }; }
  }
  const ren = renamesFrom(r.top, ref);
  const moveName = jvmMoverFrom(r.top, ref, ren, b.entries);
  const entries = b.entries.map(moveEntry(ren, moveName));
  const moved = entries.filter((v, i) => keyOf(v) !== keyOf(b.entries[i])).length;
  Object.assign(r, diffBaseline(r.violations, entries, r.cycleOf));
  if (opts.baselineRef) compareRef(r, opts.baselineRef, entries, ren, moveName);
  const keep = renameGuard(r, entries, moved, opts);
  const stale = r.fixed.filter((v) => !keep.has(keyOf(v))); // 지워도 되는 줄 · keep = 옛 경로라 base 없이는 못 지우는 줄(그 줄에 «update 로 내리라» 하면 안내가 줄을 잃게 함 · 재리뷰 RR-03)
  if (!opts.update && stale.length) r.errors.push(`고쳐진 위반 ${stale.length}개가 기준선에 남았습니다 — 같은 PR 에서 «scan --update-baseline${opts.baselineRef ? ` --baseline-ref ${opts.baselineRef}` : ""}» 로 내려 커밋하세요(남겨 두면 그 위반을 다시 넣어도 통과 · 리뷰 S-05)`);
  if (!opts.update && keep.size && r.fixed.some((v) => keep.has(keyOf(v)))) r.errors.push("파일이 인덱스에 없는 기준선 줄이 있어 base 없이는 옮기거나 지울 수 없습니다 — «scan --update-baseline --baseline-ref <base>» 로 base 를 줘서 옮기세요");
  if (opts.update) {
    const fixedKeys = new Set(r.fixed.filter((v) => !keep.has(keyOf(v))).map(keyOf));
    if (r.fixed.length || moved) fs.writeFileSync(file, baselineDoc(entries.filter((v) => !fixedKeys.has(keyOf(v)))));
    if (r.fresh.length) r.errors.push(`새 위반 ${r.fresh.length}개는 기준선에 넣지 않았습니다 — 고치거나 그 import 줄에 «devkit-arch: allow <이유>»`);
  }
  r.exit = r.fresh.length || r.grown.length || r.errors.length ? 1 : 0;
  return r;
}

/**
 * 이름 바꿈 안내·보호 → 지우면 안 되는 기준선 키 Set(재리뷰 1회차 RR-02 · RR-03)
 *   옮길 키가 남은 대조 = 실패(같은 PR 에서 갱신 안 하면 다음 PR 의 base 엔 감지할 이름 바꿈이 없음)
 *   base 없이 인덱스에도 HEAD 에도 없는 경로의 줄 = 이미 커밋한 이름 바꿈일 수 있어 «고쳐짐» 으로 안 지움(HEAD 대조로는 못 가림)
 *   HEAD 에 있고 인덱스에서 빠진 경로 = 스테이징한 삭제(또는 HEAD 기준으로 감지 못 한 이름 바꿈) → 지움(R2-04)
 */
function renameGuard(r, entries, moved, opts) {
  const keep = new Set();
  if (moved && !opts.update) r.errors.push(`이름 바꾼 파일의 기준선 줄 ${moved}개가 옛 경로입니다 — 같은 PR 에서 «scan --update-baseline${opts.baselineRef ? ` --baseline-ref ${opts.baselineRef}` : ""}» 로 옮겨 커밋하세요(안 옮기면 다음 PR 의 base 엔 감지할 이름 바꿈이 없어 새 위반으로 읽음)`);
  if (opts.baselineRef) return keep;
  const idx = r.indexFiles; // scanRepo 가 읽은 인덱스 목록 그대로(다시 읽지 않음 · 리뷰 R2-07)
  let head = null; // HEAD 목록은 인덱스에 없는 경로가 있을 때만 읽음
  const inHead = (p) => (head = head || R.treeFiles(r.top, "HEAD")).has(p);
  const lost = (p) => !/^(ext|jvm):/.test(p) && !idx.has(p) && !inHead(p); // 대상 칸 = 레포 안 파일 경로(층·모듈·순환) · ext:<패키지> · jvm:<import 이름>(4-3 리뷰 C-05)
  const gone = entries.filter((v) => lost(v.file) || lost(v.target));
  if (!gone.length) return keep;
  for (const v of gone) keep.add(keyOf(v)); // 갱신이 지우지 않고 · 고쳐진 줄 안내(check)가 «update 로 내리라» 로 안 이끄는 줄
  const hint = `기준선 줄 ${gone.length}개의 파일이 인덱스에 없습니다(${gone[0].file} 등) — 이름을 바꿔 이미 커밋했으면 HEAD 대조로는 못 찾으니 갈라진 base 를 «--baseline-ref <base>» 로 주세요`;
  if (opts.update) r.errors.push(`${hint} · 그 줄은 지우지 않았습니다`);
  else r.notices.push(hint);
  return keep;
}

/**
 * base 기준선을 못 읽을 때 대조할 줄 — base 트리를 직접 판정한 위반(키 칸만) + 순환을 쟀는지 + base 선언을 못 써서 느슨하게 쟀는지 · 못 재면 null
 * 1. base 자신의 선언으로 잼 2. base 선언을 못 쓰면(형식 오류 · 선언 루트 아래 소스 0개 = 판정 exit 1) 그래도 base 자신의 선언 범위로 잼(형식 오류는 «선언 없음» · 소스 0개 루트는 그대로 두고 검증만 건너뜀)
 *   지금 인덱스의 선언으로는 안 잼: 선언을 넓혀(TS 루트 추가) 기존 순환을 드러낸 PR 이 그 순환 줄을 기준선에 넣어도 «base 에 이미 있던 줄» 로 읽혀 통과 —
 *   base 선언이 쓸 만한 경우(기준선 정상이든 깨졌든)엔 막히는 같은 PR 이므로 선언·기준선 상태와 무관하게 같은 판정이어야 함(RR-05 · 리뷰 fffb10c5f03a)
 *   고치는 PR 은 기준선·선언을 다시 쓰더라도 «선언을 넓혀 드러난 순환» 은 고리를 끊거나 그 import 줄에 «devkit-arch: allow <이유>» 를 달아야 함(선언 변경 사유로는 순환 늘림을 안 받음)
 *   git 이 못 읽는 경우(exit 2)는 다시 안 시도
 * 조상 커밋의 형식 맞는 기준선 대신 쓰는 까닭: 조상 기준선은 그 뒤 고쳐진 줄을 품어 늘림을 느슨하게 받음 · 경로가 하나
 */
function baseViolationEntries(top, rev) {
  for (const lenientDecl of [false, true]) {
    const judged = scanRepo(top, rev, lenientDecl);
    if (judged.exit === 2) return null;
    if (judged.exit === 0) return { entries: judged.violations.map((v) => Object.fromEntries(KEY_FIELDS.map((k) => [k, v[k]]))), cycleJudged: judged.cycleOf !== null, declUnusable: lenientDecl };
  }
  return null;
}

/** base 커밋 기준선(이름 바꿈을 옮긴 뒤)보다 늘어난 줄 → r.grown */
function compareRef(r, rev, entries, ren, moveName) {
  let baseText;
  try { baseText = baselineAt(r.top, rev); } catch (e) {
    r.errors.push(`base ${rev.slice(0, 12)} 의 기준선을 못 읽음(git 이 base 트리를 못 읽음 — ${String(e.message).split("\n")[0]}) — 기준선이 «없음» 인지 알 수 없어 늘림을 대조할 근거가 없습니다 · 처음 들이는 PR 로 보고 통과시키면 새 순환을 줄과 함께 넣어도 통과하므로 막습니다(base 를 fetch 했는지 확인)`);
    return;
  }
  const prev = parseBaseline(baseText);
  if (prev.state === "none") { r.notices.push(`base 에 기준선이 없습니다(${rev.slice(0, 12)}) — 처음 들이는 PR 이라 늘림 검사를 건너뜀`); return; }
  let prevEntries = prev.entries;
  let skipCycleGrown = false;
  if (prev.state === "error") {
    // 오류로 막으면 그걸 고치는 PR 도 빨강(고칠 길 없음 · S-20) · 건너뛰면 깨진 base 아래서 늘림이 무대조로 통과(fail-open · 리뷰 C-01) → base 트리를 직접 판정한 위반과 대조
    const judged = baseViolationEntries(r.top, rev);
    if (!judged) { r.errors.push(`base ${rev.slice(0, 12)} 의 기준선이 형식 오류인데 base 트리도 판정할 수 없어(git 이 base 트리를 못 읽음) 늘림을 대조할 근거가 없습니다 — 대조 없이 통과시키면 새 순환을 줄과 함께 넣어도 통과하므로 막습니다(base 를 fetch 했는지 확인): ${prev.errors.join(" ")}`); return; }
    prevEntries = judged.entries;
    r.notices.push(`base ${rev.slice(0, 12)} 의 기준선이 형식 오류라 ${judged.declUnusable ? "base 의 선언을 못 써서 base 의 선언 범위(형식 오류면 선언 없음)로 " : ""}base 트리를 판정한 위반 목록과 대조함(이 PR 이 기준선을 고치는 중일 수 있음): ${prev.errors.join(" ")}`);
    // base·지금 둘 다 순환을 못 잼 = 순환 줄은 대조 근거 없음(R2-06 과 같은 처리 · 재리뷰 CB-01) · 지금만 잴 수 있으면 막음 유지(소스를 줄여 새 순환 줄을 넣는 길)
    skipCycleGrown = !judged.cycleJudged && r.cycleOf === null;
  }
  let grown = grownOf(prevEntries.map(moveEntry(ren, moveName || jvmMoverFrom(r.top, rev, ren, prevEntries))), entries);
  if (skipCycleGrown && grown.some((g) => g.kind === "cycle")) {
    r.notices.push(`base ${rev.slice(0, 12)} 와 지금 둘 다 소스가 상한을 넘어 순환을 못 재 기준선 순환 줄 ${grown.filter((g) => g.kind === "cycle").length}개의 늘림 대조를 확인 못 함`);
    grown = grown.filter((g) => g.kind !== "cycle");
  }
  const changed = declChangedFrom(r.top, rev);
  if (changed === null && grown.some((g) => DECL_GROWN_KINDS.has(g.kind))) r.notices.push(`선언 변경 여부를 판정 못 함 — base(${rev.slice(0, 12)})와 HEAD 의 갈라진 지점이나 그 선언 파일을 git 이 못 읽음 · 늘림 허용 안 함`);
  if (!changed) { r.grown = grown; return; }
  // 선언 변경 = 사람 리뷰 몫(CI 템플릿 머리말) · 순환·진입점 늘림은 선언을 바꾼 PR 에서도 계속 막음(사람 결정 2026-11-16 RR-05) — 선언 루트가 TS·JVM 을 백엔드로 넓혀 기존 순환이 드러나는 경우도 같음(init 이 계획에서 알림)
  r.grown = grown.filter((g) => !DECL_GROWN_KINDS.has(g.kind));
  for (const g of grown.filter((x) => DECL_GROWN_KINDS.has(x.kind))) r.notices.push(`선언이 base 와 달라 늘림을 받음 — ${keyOf(g)}(원인은 가르지 않음: 같은 PR 의 코드 변경으로 생긴 줄도 같이 받음 · 선언 변경은 사람 리뷰 몫)`);
}

/** 선언이 바뀌면 늘어날 수 있는 줄 종류 */
const DECL_GROWN_KINDS = new Set(["layer", "module", "external"]);

/** 앞 기준선에 없던 줄(순수) — 기준선은 줄이기만이라 비어야 정상 */
function grownOf(prevEntries, entries) {
  const was = new Set(prevEntries.map(keyOf));
  return entries.filter((v) => !was.has(keyOf(v)));
}

// ── 출력 · CLI ──────────────────────────────────────────────────────────

/** 사람이 읽을 줄들 */
function formatCheck(r, opts = {}) {
  const out = [];
  const withBase = opts.baseline || opts.update;
  const shown = withBase ? r.fresh : r.violations;
  const head = r.state === "none" ? "선언 없음(AR0 만)" : r.state;
  out.push(`${r.exit === 0 ? "✔" : "✘"} arch scan — ${head} · 판정 파일 ${r.checked}개 · 위반 ${r.violations.length}개${withBase ? ` · 새 위반 ${r.fresh.length}개 · 기준선에서 고쳐진 것 ${r.fixed.length}개` : ""}`);
  for (const e of r.errors) out.push(`✘ ${e}`);
  for (const v of shown) out.push(`✘ ${v.file}:${v.line} ${v.rule} — ${v.message}`);
  if (withBase && shown.some((v) => v.rule === "AR0" && v.kind === "cycle")) out.push("· 새 순환 = base 기준선에 없는 순환 간선 전부 — 이 PR 이 예외 주석으로 만든 고리나 기존 묶음 안에 import 를 더해도 해당(커밋 판정은 새 묶음만 막아 더 느슨함). 그 import 줄마다 «devkit-arch: allow <이유>» 를 달거나 고리를 끊으세요");
  for (const g of r.grown) out.push(`✘ 기준선이 늘었음 — ${keyOf(g)}(기준선은 줄이기만 · 고치거나 예외 주석)`);
  if (r.allowed.length) out.push(`· 예외 주석 ${r.allowed.length}개`);
  if (r.undecided.length) out.push(`? 미판정 import ${r.undecided.length}개(못 푼 대상 · 막지 않음)`);
  for (const n of r.notices) out.push(`⚠ ${n}`);
  return out;
}

const USAGE = "사용: scan.cjs [레포] [--json] [--baseline | --update-baseline] [--baseline-ref <rev>]";

/** 인자 → { repo, json, baseline, update, baselineRef } | null(사용법 오류) */
function parseArgs(argv) {
  const o = { repo: null, json: false, baseline: false, update: false, baselineRef: null };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--json") o.json = true;
    else if (a === "--baseline") o.baseline = true;
    else if (a === "--update-baseline") o.update = true;
    else if (a === "--baseline-ref") { if (!argv[i + 1] || argv[i + 1].startsWith("-")) return null; o.baselineRef = argv[++i]; }
    else if (a.startsWith("-") || o.repo) return null;
    else o.repo = a;
  }
  if (o.baseline && o.update) return null;
  if (o.baselineRef && !o.baseline && !o.update) return null;
  return o;
}

/** 판정 도중 던져 못 판한 실행의 결과 꼴 — check 결과와 같은 칸을 가져 측정 기록(scanRecord)이 그대로 읽음 */
const errorReport = (message) => ({ exit: 2, state: "error", errors: [message], violations: [], allowed: [], undecided: [], notices: [], checked: 0, fresh: [], fixed: [], grown: [] });

/** CLI 본체 → exit · out = { write(s) } · onResult(결과, 레포 경로) = 판정 결과를 받는 자리(devkit CLI 의 측정 기록 · 엔진 사본은 run-log 없이 돎) */
function main(argv, out = process.stdout, err = process.stderr, onResult = null) {
  const o = parseArgs(argv);
  if (!o) { err.write(USAGE + "\n"); return 2; }
  const repo = path.resolve(o.repo || process.cwd());
  if (!fs.existsSync(repo) || !fs.statSync(repo).isDirectory()) { err.write(`레포 폴더가 없습니다: ${repo}\n`); return 2; }
  let r;
  try { r = check(repo, o); } catch (e) {
    const why = String(e.message).split("\n")[0];
    if (e instanceof R.GitReadError) err.write(`✘ arch scan — 확인 못 함: ${why}(위반 판정 아님 · 리뷰 S-04)\n`);
    else err.write(`✘ arch scan — 확인 못 함: 예상 밖 오류(위반 판정 아님 · git 읽기 실패도 아님 — 원인은 아래 스택)\n${e && e.stack ? e.stack : String(e)}\n`); // 스택을 버리지 않음(리뷰 e7959a227edd)
    if (onResult) onResult(errorReport(`확인 못 함: ${why}`), repo); // 못 판 실행도 측정에 남김(리뷰 PR #2541 C-08)
    return 2;
  }
  if (onResult) onResult(r, repo); // 두 번째 인자 = 기록 대상 경로(git 을 못 읽어 r.top 이 없는 exit 2 도 대상이 비지 않게)
  if (o.json) { const { top: _t, cycleOf: _c, indexFiles: _i, ...rest } = r; out.write(JSON.stringify(rest, null, 2) + "\n"); return r.exit; }
  out.write(formatCheck(r, o).join("\n") + "\n");
  return r.exit;
}

if (require.main === module) process.exitCode = main(process.argv.slice(2));

module.exports = { BASELINE_REL, DECL_GROWN_KINDS, keyOf, readFileOrNull, scanRepo, check, parseBaseline, baselineDoc, grownOf, diffBaseline, formatCheck, parseArgs, main };
