"use strict";
/**
 * 정적 분석 기준선 공통부(feature lint-auto-install 3단계 · 제안 lint-arch-auto-install-and-py-types 수용 11) — 언어 무관 한 꼴.
 *
 * 왜 도구 자체 기준선을 안 쓰나: 단계 2 실측(pyrefly) — 도구의 기준선은 «경로·종류·설명이 같은 위반»을 개수와 상관없이 전부 숨겨, 기준선에 하나 있는
 *   파일에 같은 위반을 더 넣어도 통과함. ruff·eslint 는 기준선 기능이 아예 없음. 그래서 위반 목록을 devkit 이 직접 개수까지 셈.
 * 기준선 파일 = <프로젝트>/config/<도구>/static-baseline.json — { version: 1, tool, items: [{ path, rule, key, value }] } (path = 프로젝트 폴더 기준).
 *   key = 메시지에서 «크기·한계값» 자리의 숫자만 `#` 로 바꾼 것(복잡도 12 → 11 로 줄어도 같은 위반으로 읽음 · 함수 이름 속 숫자(parse_v2·sha256)는 그대로 둠) ·
 *   value = 그 «크기»(복잡도·인자 수·중첩 깊이·함수 줄 수). 크기 자리 = ruff `(N > M)` · eslint `of N. Maximum allowed is M` · `(N). Maximum allowed is M` —
 *   «첫 숫자»로 잡으면 이름에 숫자가 든 함수가 몇 배로 커져도 통과함(리뷰 R1-01 실측 parse_v2 12 → 40 · sha256).
 * 판정: 위반 하나가 «기준선 항목 하나를 씀» = 같은 (path·rule·key) 이고 기준선 value ≥ 지금 value. 항목은 한 번만 쓰고(개수 셈),
 *   남는 위반 = 새 위반(기준선에 없거나 · 개수를 넘었거나 · 기준선보다 더 커짐). 크기가 줄면 통과·늘면 막음(복잡도가 슬금슬금 커지는 구멍을 막음).
 */
const fs = require("fs");
const path = require("path");
const { spawnSync } = require("child_process");

const exists = (p) => { try { return fs.statSync(p).isFile(); } catch { return false; } };

// 규칙 메시지의 «크기·한계값» 자리 — 메시지 끝쪽에 오므로 마지막 일치를 씀(이름 속 괄호·숫자와 안 섞이게)
const SIZE_SLOTS = [
  { re: /\((\d+) > (\d+)\)/g, fmt: "(# > #)" },
  { re: /\bof (\d+)\. Maximum allowed is (\d+)/g, fmt: "of #. Maximum allowed is #" },
  { re: /\((\d+)\)\. Maximum allowed is (\d+)/g, fmt: "(#). Maximum allowed is #" },
  { re: /\((\d+)\)\. The maximum length is (\d+)/g, fmt: "(#). The maximum length is #" }, // detekt LongMethod(1.23.8 실측 문구)
];

/** 메시지 → { key, value } — 크기 자리의 숫자만 `#` 로 · value = 그 크기 · 크기 자리를 못 찾으면 key = 메시지 그대로, value = 0(모르는 꼴은 크기 비교 없이 개수만 셈). */
function normalize(message) {
  const text = String(message || "");
  for (const { re, fmt } of SIZE_SLOTS) {
    let last = null;
    for (const m of text.matchAll(re)) last = m;
    if (last) return { key: text.slice(0, last.index) + fmt + text.slice(last.index + last[0].length), value: Number(last[1]) };
  }
  return { key: text, value: 0 };
}

/** 파일에서 가까운 조상 폴더 중 markers 중 하나(레포 기준 상대 파일)가 있는 곳 · 없으면 루트("") — 판정과 기준선 만들기가 같은 규칙. */
function projectDirOf(root, rel, markers) {
  for (let d = path.posix.dirname(rel); ; d = path.posix.dirname(d)) {
    const dir = d === "." ? "" : d;
    if (markers.some((m) => exists(path.join(root, dir, m)))) return dir;
    if (dir === "") return "";
  }
}

/**
 * 기준선 → Map(path|rule|key → value 목록 · 큰 순) · 없으면 null · 못 읽으면 { error }.
 * staged = 커밋 훅: 작업트리가 아니라 스테이징(인덱스) 내용을 읽음 — 커밋하지 않은 기준선으로 통과하면 CI(기준선 없음 = 판정 건너뜀)와 갈림(리뷰 R1-03).
 * @param {string} root 레포 루트 @param {string} rel 레포 기준 기준선 경로 @param {boolean} staged
 */
function readBaseline(root, rel, label, staged = false) {
  let text = null;
  if (staged) {
    const r = spawnSync("git", ["show", `:${rel}`], { cwd: root, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
    text = r.status === 0 ? r.stdout : null;
  } else if (exists(path.join(root, rel))) text = fs.readFileSync(path.join(root, rel), "utf8");
  if (text === null) return null;
  try {
    const parsed = JSON.parse(text);
    if (!parsed || !Array.isArray(parsed.items)) throw new Error("items 없음");
    const budget = new Map();
    for (const x of parsed.items) {
      const k = slot(x.path, x.rule, x.key);
      budget.set(k, [...(budget.get(k) || []), Number(x.value) || 0].sort((a, b) => b - a));
    }
    return budget;
  } catch { return { error: `${label} 를 못 읽음(JSON 아님 · items 목록 없음) — 지우고 --create-baseline 으로 다시` }; }
}

const slot = (p, rule, key) => [p, rule, key].join("\u0000");

/**
 * 기준선을 쓰고 남는 새 위반 — violations: [{ path(프로젝트 기준), rule, message, line }] · budget: readBaseline 결과(없으면 null = 전부 새 위반).
 * 큰 위반부터 «자기 이상인 가장 작은 기준선 항목»을 써서(한 항목이 가장 알맞은 위반에 닿게) 개수와 크기를 함께 셈.
 */
function newViolations(violations, budget) {
  if (!budget) return [...violations];
  const left = new Map([...budget].map(([k, v]) => [k, [...v]]));
  const used = new Set();
  const order = violations.map((v, i) => ({ v, i, n: normalize(v.message) })).sort((a, b) => b.n.value - a.n.value || a.i - b.i);
  for (const { v, i, n } of order) {
    const list = left.get(slot(v.path, v.rule, n.key)) || [];
    let pick = -1;
    for (let j = 0; j < list.length; j += 1) if (list[j] >= n.value && (pick < 0 || list[j] < list[pick])) pick = j;
    if (pick >= 0) { list.splice(pick, 1); used.add(i); }
  }
  return violations.filter((_, i) => !used.has(i)).sort((a, b) => String(a.path).localeCompare(String(b.path)) || (a.line || 0) - (b.line || 0));
}

/** 위반 목록 → 기준선 파일 본문. */
function toBaselineText(tool, violations) {
  const items = violations.map((v) => ({ path: v.path, rule: v.rule, ...(({ key, value }) => ({ key, value }))(normalize(v.message)) }))
    .sort((a, b) => a.path.localeCompare(b.path) || a.rule.localeCompare(b.rule) || a.key.localeCompare(b.key) || b.value - a.value);
  return `${JSON.stringify({ version: 1, tool, items }, null, 2)}\n`;
}

/** 기준선을 새로 씀 — 이미 있으면 덮지 않음(`wx`). @returns {{count:number}|{error:string}} */
function writeNewBaseline(file, tool, violations) {
  try {
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, toBaselineText(tool, violations), { flag: "wx" });
    return { count: violations.length };
  } catch (e) { return { error: `기준선을 못 씀(${(e && e.code) || (e && e.message)})` }; }
}

module.exports = { normalize, projectDirOf, readBaseline, newViolations, toBaselineText, writeNewBaseline, exists };
