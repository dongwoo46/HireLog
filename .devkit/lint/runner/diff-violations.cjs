"use strict";
/**
 * 고친 줄 판정 — 지금 파일의 위반을 «이번 변경이 만든 것»과 «옛것»으로 가름(이슈 #3820 · 사람 결정 2026-12-24 «고친 부분만»).
 * 기준 = 같은 파일의 기준 커밋 내용에 같은 검사를 돌린 결과. 줄 번호만 견주면 다른 줄에 새로 생긴 위반(안 쓰게 된 import·타입)을 놓침.
 *   함수 단위 규칙 — 같은 (도구·규칙·크기 뺀 메시지)의 기준 항목이 지금 크기 이상이면 옛것(고친 줄 여부와 무관 · 머리 줄만 고친 경우).
 *   줄 단위 규칙 — 고친 줄에 있으면 새것. 안 고친 줄은 같은 (도구·규칙·메시지·줄 글)이 기준에 있는 만큼만 옛것(개수 셈).
 *   포맷 — 옛것 없음(손댄 파일은 통째로 정리 · #3751 · 사람 결정 2026-12-25 — 거부한 대안: 기준 대조 = 어긋난 파일의 포맷 검사가 꺼짐).
 *   줄 번호 없는 그 밖의 위반 — 기준에도 있으면 옛것.
 *   검사를 못 한 오류(규칙 이름 없음·구문 오류) — 옛것 없음(그 파일엔 다른 규칙이 하나도 안 돎).
 * 기준 판정은 기준 커밋을 통째로 푼 폴더에서 — 작업트리에서 돌리면 다른 파일을 읽는 검사(import·타입)가 지금 상태를 봐 새 위반이 옛것이 됨.
 */
const fs = require("fs");
const os = require("os");
const path = require("path");
const { spawnSync } = require("child_process");
const { normalize } = require("./static-baseline.cjs");

// 크기를 함수·파일 단위로 재는 규칙 — 긴 줄(max-len·E501)은 줄 단위라 여기 없음
const UNIT_RULES = /max-params|max-lines|complexity|max-depth|max-statements|max-nested-callbacks|C901|PLR09\d\d|LongMethod|LongParameterList|ComplexMethod|CyclomaticComplex|CognitiveComplex|NestedBlockDepth|LargeClass|TooManyFunctions|NcssCount|NPathComplexity|ExcessiveParameterList|ExcessiveMethodLength|ExcessiveClassLength/i;

const lineText = (lines, n) => (n ? String(lines[n - 1] || "").trim() : "");
const isUnit = (v) => UNIT_RULES.test(String(v.rule || ""));
const unchecked = (v) => !v.rule || /syntax|parse|^E999$/i.test(v.rule);
// 여러 줄 위반은 범위 안 어느 줄을 고쳐도 새 것 — 시작 줄만 보면 둘째 줄의 값 고침이 통과
const touches = (v, changed) => {
  for (let n = v.line; n <= (v.endLine || v.line); n += 1) if (changed.has(n)) return true;
  return false;
};

// 함수 단위 메시지에 이름이 없는 규칙(PLR0913·max-depth) — 감싼 선언의 이름이 없으면 새 함수가 옛 함수의 몫을 물려받음
const DECLARATIONS = [
  /\b(?:def|fun|function\*?|class)\s+([A-Za-z_$][\w$]*)/,
  /\b(?:const|let|var)\s+([A-Za-z_$][\w$]*)\s*(?::[^=]+)?=\s*(?:async\s+)?(?:function\b|\(|[A-Za-z_$][\w$]*\s*=>)/,
  /^\s*(?:(?:public|private|protected|static|async|override|get|set)\s+)*(?!(?:if|for|while|switch|catch)\b)([A-Za-z_$][\w$]*)\s*\([^;]*\)\s*(?::[^{;]+)?\{/,
];
function enclosing(lines, n) {
  for (let i = (n || 0) - 1; i >= 0; i -= 1) {
    for (const re of DECLARATIONS) {
      const m = re.exec(lines[i] || "");
      if (m) return m[1];
    }
  }
  return "";
}

const keyOf = (v, lines) => {
  const n = normalize(v.message);
  const at = isUnit(v) ? (v.rule === "max-lines" ? "" : enclosing(lines, v.line)) : lineText(lines, v.line);
  return { key: [v.tool, v.rule, n.key, at].join("\u0000"), value: n.value };
};

/**
 * @param {{head:object[], base:object[], headText:string, baseText:string, changed:Set<number>|null}} a
 *   changed = 지금 파일에서 더하거나 고친 줄(null = 못 구함 → 줄 단위도 기준 대조만 하지 않고 전부 새것)
 * @returns {{fresh:object[], old:object[]}} 순서 = head 순서
 */
function subtractOld({ head, base, headText, baseText, changed }) {
  const headLines = String(headText).split("\n");
  const baseLines = String(baseText).split("\n");
  const budget = new Map();
  for (const b of base) {
    const { key, value } = keyOf(b, baseLines);
    budget.set(key, [...(budget.get(key) || []), value]);
  }
  const old = new Set();
  const candidates = head.map((v, i) => ({ v, i, ...keyOf(v, headLines) }))
    .filter(({ v }) => v.tool !== "format" && !unchecked(v) && (isUnit(v) || !v.line || (changed && !touches(v, changed))))
    .sort((a, b) => b.value - a.value || a.i - b.i);
  for (const c of candidates) {
    const list = budget.get(c.key) || [];
    let pick = -1;
    for (let j = 0; j < list.length; j += 1) if (list[j] >= c.value && (pick < 0 || list[j] < list[pick])) pick = j;
    if (pick < 0) continue;
    list.splice(pick, 1);
    old.add(c.i);
  }
  return { fresh: head.filter((_, i) => !old.has(i)), old: head.filter((_, i) => old.has(i)) };
}

// ── 실행기 연결 ──

/** 이름 바꾼 파일 { 새 경로: 옛 경로 } — 옛 경로의 기준 내용과 견줌. */
function renamedFrom(git, root, range) {
  const t = git(root, ["-c", "core.quotePath=false", "diff", "--name-status", "-z", "-M", ...range]).split("\0");
  const out = new Map();
  for (let i = 0; i < t.length && t[i]; i += /^[RC]/.test(t[i]) ? 3 : 2) if (/^[RC]/.test(t[i])) out.set(t[i + 2], t[i + 1]);
  return out;
}

/** 기준 커밋 — CI 는 갈라진 자리, 커밋·편집 검사는 HEAD. 못 읽으면 던짐. */
function baseOf(git, root, since) {
  return git(root, since ? ["merge-base", since, "HEAD"] : ["rev-parse", "--verify", "HEAD^{commit}"]).trim();
}

/** 파일의 기준 내용 · 새 파일이면 null · 있는데 못 읽으면 던짐. */
function baseContent(git, root, base, rel) {
  if (!git(root, ["ls-tree", "-z", base, "--", `:(literal)${rel}`])) return null;
  return git(root, ["cat-file", "blob", `${base}:${rel}`]);
}

const lineRange = (mode, base) => (mode.since ? [base, "HEAD"] : mode.editMode ? ["HEAD"] : ["--cached"]);
const unmeasured = (entries, targets, why) => { for (const f of targets) entries[f.rel].unmeasured = `기준 커밋 결과를 못 재 파일 전체로 봄 — ${why}`; };
const firstLine = (e) => String((e && e.message) || e).split("\n")[0];

// ── 기준 트리 ──

const LINT_CONFIG = /^(eslint\.config\.\w+|\.eslintrc(\.\w+)?|tsconfig.*\.json|pyproject\.toml|\.?ruff\.toml|pyrefly\.toml)$/;
const INSTALL_DIRS = ["node_modules", ".venv", "venv"];
const STALE_MS = 3600 * 1000;
const isDir = (p) => { try { return fs.statSync(p).isDirectory(); } catch { return false; } };

/** 신호로 끊긴 앞 실행이 남긴 폴더 정리(트리 전체 사본이라 큼). */
function sweepStale() {
  let names = [];
  try { names = fs.readdirSync(os.tmpdir()).filter((n) => n.startsWith("devkit-lintbase-")); } catch { return; }
  for (const n of names) {
    const dir = path.join(os.tmpdir(), n);
    try { if (Date.now() - fs.statSync(dir).mtimeMs > STALE_MS) fs.rmSync(dir, { recursive: true, force: true }); } catch { /* 다른 실행이 지우는 중 */ }
  }
}

/** 안 커밋되는 설치 폴더는 이어 주고, 검사 설정은 지금 것으로 덮음(기준 판정도 지금 규칙으로). */
function overlay(root, dir, rels) {
  const dirs = new Set([""]);
  for (const rel of rels) for (let d = path.posix.dirname(rel); d !== "."; d = path.posix.dirname(d)) dirs.add(d);
  for (const d of dirs) {
    if (!isDir(path.join(root, d))) continue;
    fs.mkdirSync(path.join(dir, d), { recursive: true });
    for (const n of fs.readdirSync(path.join(root, d))) {
      const from = path.join(root, d, n);
      const to = path.join(dir, d, n);
      if (INSTALL_DIRS.includes(n) && isDir(from) && !fs.existsSync(to)) fs.symlinkSync(from, to, "junction");
      else if (LINT_CONFIG.test(n)) fs.cpSync(from, to, { force: true });
    }
  }
  const own = path.join(root, ".devkit", "lint");
  if (isDir(own)) fs.cpSync(own, path.join(dir, ".devkit", "lint"), { recursive: true, force: true });
}

/** 기준 커밋의 트리를 푼 폴더 — 임시 인덱스라 작업 인덱스는 안 건드림. 못 만들면 던짐. */
function baseTree(root, base, rels) {
  sweepStale();
  const tmp = fs.realpathSync(fs.mkdtempSync(path.join(os.tmpdir(), "devkit-lintbase-")));
  const remove = () => fs.rmSync(tmp, { recursive: true, force: true });
  const dir = path.join(tmp, "tree");
  const env = { ...process.env, GIT_INDEX_FILE: path.join(tmp, "index") };
  try {
    for (const args of [["read-tree", base], ["checkout-index", "-a", "-f", `--prefix=${dir}/`]]) {
      const r = spawnSync("git", args, { cwd: root, env, encoding: "utf8" });
      if (r.status !== 0) throw new Error(`기준 트리를 못 풂(git ${args[0]} exit ${r.status})`);
    }
    overlay(root, dir, rels);
  } catch (e) { remove(); throw e; }
  return { dir, remove };
}

/** 위반이 난 파일만 기준 내용으로 다시 판정 — { texts, baseEntries } · 새 파일은 빠짐. */
async function judgeBase(root, targets, entries, mode, h, base) {
  const renames = renamedFrom(h.git, root, lineRange(mode, base));
  const texts = new Map();
  const files = [];
  for (const f of targets) {
    const oldRel = renames.get(f.rel) || f.rel;
    let text;
    try { text = baseContent(h.git, root, base, oldRel); } catch (e) { unmeasured(entries, [f], firstLine(e)); continue; }
    if (text === null) continue; // 새 파일 = 모든 줄이 새 줄
    texts.set(f.rel, text);
    files.push({ rel: f.rel, oldRel, lang: f.lang, text, blob: null });
  }
  const baseEntries = Object.fromEntries(files.map((f) => [f.rel, { lang: f.lang, ran: [], passed: true, missing: [], violations: [] }]));
  if (files.length) await h.judge(root, files, baseEntries, base);
  return { texts, baseEntries };
}

/** 한 파일의 entry 에서 옛것을 뺌. */
function dropFromEntry(e, baseEntry, texts, changed) {
  const { fresh, old } = subtractOld({ head: e.violations, base: baseEntry.violations, ...texts, changed });
  e.violations = fresh;
  if (old.length) e.old = old.length;
  if (!fresh.length) e.passed = true;
}

/**
 * entries 의 위반에서 옛것을 뺌 — 남는 것이 없으면 통과 · 옛 건수는 entries[rel].old.
 * @param {{editMode:boolean, since:string|null}} mode
 * @param {{git:Function, judge:Function, changedLines:Function}} h judge(root, files, entries, baseCommit) = 기준 내용 판정
 */
async function dropOld(root, files, entries, mode, h) {
  const targets = files.filter((f) => entries[f.rel].violations.length && !entries[f.rel].error);
  if (!targets.length) return;
  let judged;
  try { judged = await judgeBase(root, targets, entries, mode, h, baseOf(h.git, root, mode.since)); }
  catch (e) { unmeasured(entries, targets, firstLine(e)); return; }
  const changed = h.changedLines(root, targets.map((f) => f.rel), mode.editMode, mode.since);
  for (const f of targets) {
    const b = judged.baseEntries[f.rel];
    if (!b) continue;
    if (b.error) { unmeasured(entries, [f], b.error); continue; }
    dropFromEntry(entries[f.rel], b, { headText: f.text, baseText: judged.texts.get(f.rel) }, changed[f.rel]);
  }
}

module.exports = { subtractOld, dropOld, baseTree, UNIT_RULES };
