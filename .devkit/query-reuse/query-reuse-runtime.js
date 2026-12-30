#!/usr/bin/env node
// vendored from devkit v1.14.0 tools/query-reuse-runtime.js
"use strict";
/**
 * query-reuse-runtime — 조항 CS34(한 작업 단위 안 같은 조회는 한 번)의 실행 중 절반을 판정. 정적 판정(query-reuse-check R2)이 못 보는
 *   «컴포넌트·층을 건너 반복된 조회»를 계측이 쓴 사건 기록으로 셈.
 * 설계: docs/proposals/2026-12-17-query-reuse-runtime-wiring/why.md D1~D5 · 사람 결정 2026-12-15 «실행 중 중복 = 래칫»
 *
 * 기록(JSONL 한 줄 = 사건 하나): {kind:"query"|"call", unit, scope, key, shape, tag?}
 *   unit = 판정 단위 이름(서버 = 메서드+라우트) · scope = 그 단위 한 번 실행의 id · key = 값까지 넣은 키(솔트 해시) · shape = 값 뺀 모양
 *   tag = 세지 않는 사건(조항 «세지 않는 것» 과 1:1) — 닫힌 6개 밖의 값은 형식 오류이고 면제되지 않음(오타가 위반을 통과시키지 않게)
 * 판정: (unit, scope, key) 별 횟수 n ≥ 2 면 중복 n-1 · 기준선 칸 = unit|shape(값 없는 키라 시험 데이터의 무작위 id 가 바뀌어도 같은 칸)
 *   칸 값 = 한 scope 안 최대 중복(실행 횟수와 무관) · 늘면 실패, 줄면 통과 + 기준선 줄이기 안내
 *
 * 사용(--help): node tools/query-reuse-runtime.js --file <기록> [--baseline <경로>] [--cwd <폴더>] [--require-baseline] [--baseline-write] [--json]
 *   기준선 기본 경로 = <현재 폴더>/.devkit/query-reuse/runtime-baseline.json
 *   query-reuse-check.js runtime 이 같은 main 을 부름 · 소비 레포 CI 는 도장 사본(.devkit/query-reuse/query-reuse-runtime.js)을 부름
 * 종료 코드: 0 통과·현황 기록(기준선 없음) · 1 중복 늘어남·형식 오류·늘리는 기준선 갱신 거부 · 2 판정 못 함(기록 없음·빈 기록)
 *   · 3 기준선 없음(--require-baseline · 파일 삭제로 CI 를 통과하지 못하게) · 4 사용 오류
 * node 기본 모듈만 씀(도장 사본 한 파일로 돎 · tests/query-reuse-runtime.test.js 가 고정)
 * 쓰임 측정: CI 단계(소비 레포 templates/ci/query-reuse-runtime.yml)의 종료 코드 · 도구 자체 기록 없음(레포 밖 CI 에서 돎)
 * 시험 tests/query-reuse-runtime.test.js · 계측 계약 tests/query-reuse-runtime-templates.test.js
 */
const fs = require("fs");
const path = require("path");

const TAGS = Object.freeze(["retry", "poll", "refocus", "invalidate", "pull-refresh", "dev-strict"]);
const KINDS = new Set(["query", "call"]);
const FIELDS = ["unit", "scope", "key", "shape"];
const BASELINE_REL = ".devkit/query-reuse/runtime-baseline.json";

/** 한 줄 → 사건 또는 오류 사유(순수). 모르는 tag 사건은 세는 사건으로 돌려줌(면제 안 함). */
function parseLine(raw) {
  let o;
  try { o = JSON.parse(raw); } catch (_) { return { reason: "JSON 이 아님" }; }
  if (!o || typeof o !== "object" || Array.isArray(o)) return { reason: "객체가 아님" };
  if (!KINDS.has(o.kind)) return { reason: `kind 는 query·call 중 하나(받은 값 ${JSON.stringify(o.kind)})` };
  const missing = FIELDS.filter((f) => typeof o[f] !== "string" || !o[f]);
  if (missing.length) return { reason: `빈 필드: ${missing.join(", ")}` };
  const event = { kind: o.kind, unit: o.unit, scope: o.scope, key: o.key, shape: o.shape, tag: null };
  if (o.tag === undefined || o.tag === null) return { event };
  if (TAGS.includes(o.tag)) return { event: { ...event, tag: o.tag } };
  return { event, reason: `모르는 tag ${JSON.stringify(o.tag)} — 세지 않는 tag 는 ${TAGS.join("·")} 뿐(면제하지 않고 셈)` };
}

/** 기록 글 → {events, errors:[{line, reason}]}(순수). 빈 줄은 건너뜀. */
function parse(text) {
  const events = [];
  const errors = [];
  String(text || "").split("\n").forEach((raw, i) => {
    if (!raw.trim()) return;
    const r = parseLine(raw.replace(/\r$/, ""));
    if (r.event) events.push(r.event);
    if (r.reason) errors.push({ line: i + 1, reason: r.reason });
  });
  return { events, errors };
}

/** tag 없는 사건만 (unit, scope, key) 별로 세어 2건 이상 = 중복(순수). extra = 한 번을 뺀 나머지. */
function duplicates(events) {
  const by = new Map();
  for (const e of events) {
    if (e.tag) continue;
    const k = JSON.stringify([e.unit, e.scope, e.key]);
    const cur = by.get(k) || { kind: e.kind, unit: e.unit, scope: e.scope, key: e.key, shape: e.shape, count: 0 };
    cur.count += 1;
    by.set(k, cur);
  }
  return [...by.values()].filter((d) => d.count > 1).map((d) => ({ ...d, extra: d.count - 1 }));
}

const cellOf = (d) => `${d.unit}|${d.shape}`;

/** 중복 → 기준선 칸(unit|shape) 별 최대 중복(순수). */
function snapshot(dups) {
  const out = {};
  for (const d of dups) out[cellOf(d)] = Math.max(out[cellOf(d)] || 0, d.extra);
  return out;
}

/** 기준선 대비 늘어난 칸·줄어든 칸(순수). 기준선에 없는 칸 = 0. 정적 baseline --write 의 «늘리는 갱신 거부» 와 같은 판정. */
function compare(base, now) {
  const cells = new Set([...Object.keys(base || {}), ...Object.keys(now || {})]);
  const grew = [];
  const shrank = [];
  for (const c of cells) {
    const was = (base && base[c]) || 0;
    const is = (now && now[c]) || 0;
    if (is > was) grew.push({ cell: c, was, now: is });
    else if (is < was) shrank.push({ cell: c, was, now: is });
  }
  return { grew, shrank };
}

function readBaseline(file) {
  let text;
  try { text = fs.readFileSync(file, "utf8"); } catch (_) { return { missing: true }; }
  try {
    const o = JSON.parse(text);
    if (!o || typeof o.duplicates !== "object" || o.duplicates === null) return { bad: "duplicates 칸이 없음" };
    return { duplicates: o.duplicates };
  } catch (e) { return { bad: "JSON 이 아님" }; }
}

const fmtDup = (d) => `${d.unit} · ${d.shape} — 한 실행에 ${d.count}번(scope ${d.scope})`;
const fmtCell = (c) => `${c.cell} — 기준선 ${c.was} → 지금 ${c.now}`;

function writeBaseline(file, snap) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, `${JSON.stringify({ version: 1, duplicates: snap }, null, 2)}\n`);
}

/**
 * 판정 한 번(I/O: 기록·기준선 읽기, --baseline-write 때만 씀).
 * @returns {{code:number, lines:string[], json:object}}
 */
function evaluate(o) {
  let text = "";
  try { text = fs.readFileSync(o.file, "utf8"); } catch (_) { text = ""; }
  const { events, errors } = parse(text);
  if (!events.length && !errors.length) return { code: 2, lines: [`판정 못 함: 기록 없음 — ${o.file} 이 없거나 비었습니다(계측을 켠 시험이 돌았는지 확인 · DEVKIT_QUERY_REUSE_RUNTIME)`], json: { verdict: "no-records" } };
  const dups = duplicates(events);
  const snap = snapshot(dups);
  const base = readBaseline(o.baseline);
  const errLines = errors.map((e) => `형식 오류 ${e.line}번째 줄: ${e.reason}`);
  const head = [`사건 ${events.length}건 · 중복 ${dups.length}건${errors.length ? ` · 형식 오류 ${errors.length}건` : ""}`, ...errLines];
  const json = { events: events.length, duplicates: dups, snapshot: snap, errors };
  if (base.bad) return { code: 1, lines: [...head, `기준선을 읽지 못함(${o.baseline}): ${base.bad}`], json: { ...json, verdict: "bad-baseline" } };
  if (o.baselineWrite) return baselineWrite(o, base, snap, head, json, errors);
  if (base.missing && o.requireBaseline) return { code: 3, lines: [...head, `기준선 없음 — ${o.baseline} 이 있어야 CI 가 판정합니다(배선 PR 이 시험 실행으로 쓴 기준선을 같이 싣습니다)`], json: { ...json, verdict: "no-baseline" } };
  if (base.missing) return { code: errors.length ? 1 : 0, lines: [...head, "현황 기록(기준선 없음) — 판정 없이 지금 중복만 보입니다:", ...dups.map(fmtDup), `기준선을 쓰려면 같은 명령에 --baseline-write`], json: { ...json, verdict: errors.length ? "format-error" : "survey" } };
  const { grew, shrank } = compare(base.duplicates, snap);
  if (grew.length) return { code: 1, lines: [...head, `같은 작업 단위 안 같은 조회가 늘었습니다(CS34) — ${grew.length}칸`, ...grew.map(fmtCell), ...dups.filter((d) => grew.some((g) => g.cell === cellOf(d))).map(fmtDup)], json: { ...json, grew, shrank, verdict: "grew" } };
  const tail = shrank.length ? [`기준선 줄이기 — ${shrank.length}칸이 줄었습니다. 같은 명령에 --baseline-write 로 기준선을 따라 줄입니다`, ...shrank.map(fmtCell)] : ["기준선 안 — 늘어난 중복 없음"];
  return { code: errors.length ? 1 : 0, lines: [...head, ...tail], json: { ...json, grew, shrank, verdict: errors.length ? "format-error" : "pass" } };
}

function baselineWrite(o, base, snap, head, json, errors) {
  if (errors.length) return { code: 1, lines: [...head, "형식 오류가 있는 기록으로는 기준선을 쓰지 않습니다"], json: { ...json, verdict: "format-error" } };
  if (!base.missing) {
    const { grew } = compare(base.duplicates, snap);
    if (grew.length) return { code: 1, lines: [...head, `기준선을 늘리는 갱신은 거부합니다(래칫) — 늘어난 칸 ${grew.length}건`, ...grew.map(fmtCell)], json: { ...json, grew, verdict: "refused" } };
  }
  writeBaseline(o.baseline, snap);
  return { code: 0, lines: [...head, `기준선 기록: ${o.baseline} (${Object.keys(snap).length}칸)`], json: { ...json, verdict: "written" } };
}

const USAGE = [
  "사용: node tools/query-reuse-runtime.js --file <기록> [--baseline <경로>] [--cwd <폴더>] [--require-baseline] [--baseline-write] [--json]",
  `  기준선 기본 = <현재 폴더>/${BASELINE_REL}`,
  "종료 코드: 0 통과·현황 기록 · 1 늘어남·형식 오류·늘리는 갱신 거부 · 2 판정 못 함(기록 없음) · 3 기준선 없음(--require-baseline) · 4 사용 오류",
].join("\n");

const VALUED = new Set(["--file", "--baseline", "--cwd"]);
const FLAGS = new Set(["--require-baseline", "--baseline-write", "--json"]);

/** 인자 → 선택(순수). 모르는 인자·값 빠짐 = null. */
function parseArgs(argv) {
  const o = { flags: new Set() };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (VALUED.has(a)) {
      if (i + 1 >= argv.length) return null;
      o[a.slice(2)] = argv[++i];
    } else if (FLAGS.has(a)) o.flags.add(a);
    else return null;
  }
  return o.file ? o : null;
}

function main(argv) {
  if (argv.includes("--help") || argv.includes("-h")) { console.log(USAGE); return 0; }
  const a = parseArgs(argv);
  if (!a) { console.error(USAGE); return 4; }
  const cwd = a.cwd || process.cwd();
  const r = evaluate({
    file: path.resolve(cwd, a.file),
    baseline: path.resolve(cwd, a.baseline || BASELINE_REL),
    requireBaseline: a.flags.has("--require-baseline"),
    baselineWrite: a.flags.has("--baseline-write"),
  });
  if (a.flags.has("--json")) console.log(JSON.stringify({ code: r.code, ...r.json }, null, 2));
  else (r.code === 0 ? console.log : console.error)(["[devkit] 실행 중 조회 중복(CS34)", ...r.lines.map((l) => `  ${l}`)].join("\n"));
  return r.code;
}

module.exports = { TAGS, BASELINE_REL, parse, parseLine, duplicates, snapshot, compare, evaluate, parseArgs, main };

if (require.main === module) process.exitCode = main(process.argv.slice(2));
