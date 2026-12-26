"use strict";
/**
 * JVM 포맷(kind format · feature format-static-checks 5단계 J2 · 설계 10.1) — .kt·.kts = ktlint · .java = google-java-format.
 *
 * 도구: jvm-tools.cjs 의 launch() 로만(판·sha256 고정 캐시 · PATH 의 다른 판 안 씀) · 없으면 missing(커밋 훅 «증명 없음» · CI 실패).
 *   Java 하한은 판 표 javaMin(gjf 2.0.0 = 21 · ktlint = 8) — 모자라면 missing 에 «java <판>».
 * 호출 단위: 도구마다 대상 파일 전부를 한 번에(시간 대부분이 JVM 기동 — 실측 2026-11-15).
 * 내용: 스테이징·작업트리 글을 임시 폴더에 같은 상대경로로 옮겨 검사 · 그 경로의 조상 .editorconfig 를 같이 옮김(ktlint 가 스스로 읽음) ·
 *   레포 루트 사본엔 root = true(레포 밖 .editorconfig 를 안 읽음 — 로컬·CI 같은 판정).
 * 증명: ktlint 는 맞는 파일·건너뛴 파일이 둘 다 exit 0 `[]`(ktlint_standard = disabled 실측) → 줄 끝 공백 카나리 사본을 같은 실행에 넣어
 *   카나리가 지적될 때만 증명 · @Suppress("ktlint…")·ktlint-disable 파일은 증명 없음. gjf 는 건너뛸 길이 없음.
 * Java 들여쓰기: 레포 .editorconfig 가 그 .java 에 indent_size = 4 면 --aosp(4칸), 아니면 구글 2칸 — gjf 는 설정 파일이 없음.
 * 고치기: ktlint -F · gjf --replace — 판정과 같은 임시 폴더·같은 플래그로 고친 글을 레포 파일에 되씀.
 * 기준선(J6 · 사람 결정 2026-11-15): 파일마다 가장 가까운 조상 폴더의 config/ktlint/baseline.xml(Gradle ktlint 플러그인 꼴 · 경로는 그 프로젝트 기준)
 *   이 있으면 --baseline 으로 그 위반을 안 막음 — ktlint 는 기준선 경로를 cwd 기준으로 맞추므로 그 프로젝트 폴더 사본에서 실행 · 프로젝트마다 한 번.
 */
const fs = require("fs");
const os = require("os");
const path = require("path");
const { spawnSync } = require("child_process");
const T = require("./jvm-tools.cjs");

const TOOL = { kotlin: "ktlint", java: "google-java-format" };
const KT_CANARY = "val __devkit_fmt_canary__ = 1 \n"; // 줄 끝 공백 = ktlint no-trailing-spaces(고칠 수 있음)
const SPAWN = { encoding: "utf8", timeout: 120000, maxBuffer: 64 * 1024 * 1024 };

// ── .editorconfig(gjf 들여쓰기 판정) ─────────────────────────────────────────

function escapeRe(c) { return /[.+^$()|\\/]/.test(c) ? `\\${c}` : c; }

/** {a,b} 와 {n..m} — 닫는 } 가 없으면 글자 { 그대로. @returns {[string, number]} [정규식 조각, 다음 위치] */
function braceRe(p, i) {
  let depth = 0, j = i;
  for (; j < p.length; j++) { if (p[j] === "{") depth++; else if (p[j] === "}" && --depth === 0) break; }
  if (j >= p.length) return ["\\{", i + 1];
  const body = p.slice(i + 1, j);
  const range = /^(-?\d+)\.\.(-?\d+)$/.exec(body);
  if (range) {
    const [a, b] = [Number(range[1]), Number(range[2])].sort((x, y) => x - y);
    return [b - a <= 1000 ? `(?:${Array.from({ length: b - a + 1 }, (_, k) => a + k).join("|")})` : "-?\\d+", j + 1];
  }
  const parts = []; let cur = "", d = 0;
  for (const c of body) { if (c === "," && d === 0) { parts.push(cur); cur = ""; continue; } if (c === "{") d++; if (c === "}") d--; cur += c; }
  parts.push(cur);
  return [parts.length > 1 ? `(?:${parts.map(globRe).join("|")})` : `\\{${globRe(body)}\\}`, j + 1];
}

/** editorconfig 글롭 → 정규식 본문(별표 둘 = 아무 깊이 · 별표 하나 = / 안 넘음 · ? · [..] · [!..] · {a,b} · {n..m}). */
function globRe(p) {
  let out = "";
  for (let i = 0; i < p.length;) {
    const c = p[i];
    if (c === "*" && p[i + 1] === "*") { out += ".*"; i += 2; continue; }
    if (c === "*") { out += "[^/]*"; i++; continue; }
    if (c === "?") { out += "[^/]"; i++; continue; }
    if (c === "\\" && i + 1 < p.length) { out += escapeRe(p[i + 1]); i += 2; continue; }
    if (c === "[") { const j = p.indexOf("]", i + 1); if (j > i) { out += `[${p.slice(i + 1, j).replace(/^!/, "^").replace(/\\/g, "\\\\")}]`; i = j + 1; continue; } }
    if (c === "{") { const [re, next] = braceRe(p, i); out += re; i = next; continue; }
    out += escapeRe(c); i++;
  }
  return out;
}

/** 섹션 글롭이 그 .editorconfig 폴더 기준 상대경로에 맞나 — / 없는 글롭은 아무 깊이의 파일 이름. */
function sectionMatches(glob, relFromDir) {
  const anchored = glob.includes("/");
  const body = globRe(anchored ? glob.replace(/^\//, "") : glob);
  return new RegExp(`^${anchored ? "" : "(?:.*/)?"}${body}$`).test(relFromDir);
}

/** .editorconfig 한 파일 → { root, sections: [{glob, props}] } · 주석(# ;)·빈 줄 무시 · 키는 소문자. */
function parseEditorconfig(text) {
  const out = { root: false, sections: [] };
  let cur = null;
  for (const raw of String(text).split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith("#") || line.startsWith(";")) continue;
    const sec = /^\[(.*)\]$/.exec(line);
    if (sec) { cur = { glob: sec[1], props: {} }; out.sections.push(cur); continue; }
    const kv = /^([^=:]+?)\s*[=:]\s*(.*)$/.exec(line);
    if (!kv) continue;
    const key = kv[1].toLowerCase();
    if (cur) cur.props[key] = kv[2]; else if (key === "root") out.root = kv[2].toLowerCase() === "true";
  }
  return out;
}

/** 레포 상대경로 파일에 걸리는 .editorconfig 값 — 깊은 파일이 이김 · root = true 에서 위로 안 감 · 레포 밖은 안 봄. */
function editorconfigOf(root, rel) {
  const dirs = ancestorDirs(rel);
  const chain = [];
  for (let k = dirs.length - 1; k >= 0; k--) {
    let text;
    try { text = fs.readFileSync(path.join(root, dirs[k], ".editorconfig"), "utf8"); } catch { continue; }
    const ec = parseEditorconfig(text);
    chain.unshift({ dir: dirs[k], ec });
    if (ec.root) break;
  }
  const props = {};
  for (const { dir, ec } of chain) {
    const relFromDir = dir ? rel.slice(dir.length + 1) : rel;
    for (const s of ec.sections) if (sectionMatches(s.glob, relFromDir)) Object.assign(props, s.props);
  }
  return props;
}

/** 그 파일에서 가장 가까운 조상 폴더 중 sub(예: config/ktlint/baseline.xml)가 있는 폴더 · 없으면 null. 레포 밖은 안 봄. */
function nearestDir(root, rel, sub) {
  const dirs = ancestorDirs(rel);
  for (let k = dirs.length - 1; k >= 0; k--) {
    try { if (fs.statSync(path.join(root, dirs[k], sub)).isFile()) return dirs[k]; } catch { /* 없음 */ }
  }
  return null;
}

/** 키 함수로 묶기 — 순서 유지. @returns {[any, any[]][]} */
function groupBy(list, keyOf) {
  const m = new Map();
  for (const x of list) { const k = keyOf(x); if (!m.has(k)) m.set(k, []); m.get(k).push(x); }
  return [...m.entries()];
}

const KT_BASELINE = "config/ktlint/baseline.xml";

/** "a/b/c.kt" → ["", "a", "a/b"] */
function ancestorDirs(rel) {
  const parts = rel.split("/").slice(0, -1);
  return ["", ...parts.map((_, i) => parts.slice(0, i + 1).join("/"))];
}

const javaStyle = (root, rel) => (editorconfigOf(root, rel).indent_size === "4" ? "aosp" : "google");
const STYLE_NAME = { google: "구글 2칸", aosp: "AOSP 4칸" };

/** 파일에서 ktlint 를 끈 표시 — 있으면 통과여도 증명 안 함. */
const ktlintSuppressed = (text) => /@(?:file:)?Suppress(?:Warnings)?\s*\([^)]*"ktlint/.test(String(text)) || /ktlint-disable/.test(String(text));

// ── 임시 폴더(같은 상대경로 + 조상 .editorconfig) ─────────────────────────────

/** @param {{rel:string, text:string, tree:string}[]} items → { base, at(tree, rel) } · 끝나면 rm(base) */
function mirror(root, items) {
  const base = fs.realpathSync(fs.mkdtempSync(path.join(os.tmpdir(), "devkit-jvm-")));
  const at = (tree, rel) => path.join(base, tree, ...rel.split("/"));
  const copied = new Set();
  for (const it of items) {
    fs.mkdirSync(path.dirname(at(it.tree, it.rel)), { recursive: true });
    fs.writeFileSync(at(it.tree, it.rel), it.text);
    for (const d of ancestorDirs(it.rel)) copyEditorconfig(root, d, path.join(base, it.tree, ...d.split("/").filter(Boolean)), copied);
  }
  return { base, at };
}

function copyEditorconfig(root, dir, destDir, copied) {
  const dest = path.join(destDir, ".editorconfig");
  if (copied.has(dest)) return;
  copied.add(dest);
  let text = null;
  try { text = fs.readFileSync(path.join(root, dir, ".editorconfig"), "utf8"); } catch { text = null; }
  if (dir === "") text = rootedEditorconfig(text);
  if (text === null) return;
  fs.mkdirSync(destDir, { recursive: true });
  fs.writeFileSync(dest, text);
}

/** 레포 루트 사본 — 머리말에 root 키가 없으면 root = true 를 붙임(없는 파일이면 그 한 줄). */
function rootedEditorconfig(text) {
  if (text === null) return "root = true\n";
  const preamble = text.split(/^\s*\[/m)[0];
  return /^\s*root\s*[=:]/im.test(preamble) ? text : `root = true\n${text}`;
}

// ── 도구 준비·실행 ─────────────────────────────────────────────────────────────

let javaSeen;
const javaNow = () => (javaSeen === undefined ? (javaSeen = T.javaMajor()) : javaSeen);

/** 도구 실행 명령 · 없거나 Java 가 모자라면 { missing } */
function prepare(name) {
  const cmd = T.launch(name);
  if (!cmd) return { missing: name };
  const need = T.specOf(name).javaMin;
  const got = javaNow();
  if (got === null || got < need) return { missing: `java ${need}` };
  return { cmd };
}

const firstLine = (s) => String(s || "").trim().split("\n")[0];
const runTool = (cmd, args, cwd) => spawnSync(cmd.cmd, [...cmd.args, ...args], { ...SPAWN, cwd });
/** 실행 자체가 실패했나(시간 초과·실행 불가) — 그렇다면 사유. */
const spawnFailure = (r) => (r.error ? r.error.message : r.status === null ? `신호 ${r.signal || "?"}로 멈춤` : null);

const withCanary = (text) => `${text}${!text || text.endsWith("\n") ? "" : "\n"}${KT_CANARY}`;
const canaryLine = (text) => `${text}${!text || text.endsWith("\n") ? "" : "\n"}`.split("\n").length;

/**
 * ktlint JSON 보고 — 출력 파일이 없거나 못 읽으면 오류(잘못된 인자도 위반과 같은 exit 1 · 실측).
 * @returns {{byPath: Map<string, object[]>} | {error: string}}
 */
function ktlintReport(r, out, cwd) {
  const failed = spawnFailure(r);
  if (failed) return { error: failed };
  if (r.status !== 0 && r.status !== 1) return { error: `exit ${r.status}${r.stderr ? ` · ${firstLine(r.stderr)}` : ""}` };
  let rows;
  try { rows = JSON.parse(fs.readFileSync(out, "utf8")); } catch { rows = null; }
  if (!Array.isArray(rows) || (r.status === 1 && !rows.length)) return { error: `exit ${r.status}${firstLine(r.stdout || r.stderr) ? ` · ${firstLine(r.stdout || r.stderr)}` : ""}` };
  return { rows: rows.map((x) => [path.resolve(cwd, x.file), x.errors || []]) };
}

/** ktlint 한 번 실행 — items 를 임시 폴더에 두고 fix 면 -F · 끝나면 고친 글도 돌려줌 · dir = 기준선 프로젝트 폴더(null = 기준선 없음). */
function ktlintRun(root, cmd, items, fix, dir = null) {
  const m = mirror(root, items);
  try {
    const out = path.join(m.base, "ktlint-report.json");
    const cwd = dir === null ? m.base : path.join(m.base, "real", ...dir.split("/").filter(Boolean)); // 기준선 경로 = 프로젝트 기준 · 카나리(canary 나무)는 안 맞음
    fs.mkdirSync(cwd, { recursive: true });
    const bl = dir === null ? [] : [`--baseline=${path.join(root, dir, KT_BASELINE)}`];
    const r = runTool(cmd, [...(fix ? ["-F"] : []), ...bl, `--reporter=json,output=${out}`, ...items.map((i) => m.at(i.tree, i.rel))], cwd);
    const rep = ktlintReport(r, out, cwd);
    if (rep.error) return rep;
    const byPath = matchReport(rep.rows, items.map((i) => m.at(i.tree, i.rel)));
    if (byPath.error) return byPath;
    const errorsOf = (tree, rel) => byPath.get(m.at(tree, rel)) || [];
    const textOf = (tree, rel) => fs.readFileSync(m.at(tree, rel), "utf8");
    return { errorsOf, after: items.map((i) => ({ ...i, out: textOf(i.tree, i.rel) })) };
  } finally {
    fs.rmSync(m.base, { recursive: true, force: true });
  }
}

/**
 * 도구 보고의 경로 → 입력 경로 대조표. 보고에 입력 밖 경로가 하나라도 있으면 오류 — 못 맞춘 지적을 조용히 버리면 그 파일이 통과로 남음
 * (리뷰 P-01: detekt 16진 문자 참조로 한글 경로 지적이 전부 사라진 거짓 초록 · 같은 꼴 ktlint·gjf·PMD 도 이 함수로만 맞춤).
 * 비교 열쇠 = path.resolve + NFC(유니코드 같은 글자의 다른 바이트 꼴을 같게).
 * @param {Iterable<[string, any]>} reported [보고 경로, 값] @param {string[]} expected 입력 절대경로 @returns {{get:(p:string)=>any}|{error:string}}
 */
const reportKey = (p) => path.resolve(String(p)).normalize("NFC");
function matchReport(reported, expected) {
  const want = new Set(expected.map(reportKey));
  const map = new Map();
  for (const [p, v] of reported) {
    const k = reportKey(p);
    if (!want.has(k)) return { error: `보고서 경로를 입력과 못 맞춤: ${p}` };
    map.set(k, v);
  }
  return { get: (p) => map.get(reportKey(p)) };
}

/** 그 파일 실패 — 앞 도구의 오류를 덮지 않고 이어 붙임(한 파일에 ktlint·detekt 또는 gjf·PMD 오류가 함께 날 수 있음). */
function fail(e, msg) { e.passed = false; e.error = e.error ? `${e.error} · ${msg}` : msg; }

const syntaxError = (errs) => errs.find((x) => !x.rule);
const syntaxText = (tool, x) => `${tool} 문법 오류 ${x.line}:${x.column} ${x.message}`;

// ── 판정 ─────────────────────────────────────────────────────────────────────

/** 대상 중 도구를 못 쓰는 파일은 missing 에 적고 남은 파일만. */
function usable(lang, files, entries) {
  const p = prepare(TOOL[lang]);
  if (p.missing) { for (const f of files) entries[f.rel].missing.push(p.missing); return null; }
  return p.cmd;
}

function judgeKtlint(root, files, entries, proof, fixCmd) {
  const cmd = files.length && usable("kotlin", files, entries);
  if (!cmd) return;
  for (const [dir, group] of groupBy(files, (f) => nearestDir(root, f.rel, KT_BASELINE))) judgeKtlintGroup(root, cmd, group, entries, proof, fixCmd, dir);
}

function judgeKtlintGroup(root, cmd, files, entries, proof, fixCmd, dir) {
  const proving = proof ? files.filter((f) => !ktlintSuppressed(f.text)) : [];
  const items = [...files.map((f) => ({ rel: f.rel, text: f.text, tree: "real" })), ...proving.map((f) => ({ rel: f.rel, text: withCanary(f.text), tree: "canary" }))];
  const res = ktlintRun(root, cmd, items, false, dir);
  for (const f of files) {
    const e = entries[f.rel];
    if (res.error) { fail(e, `ktlint 실행 실패(${res.error})`); continue; }
    const errs = res.errorsOf("real", f.rel);
    const bad = syntaxError(errs);
    if (bad) { fail(e, syntaxText("ktlint", bad)); continue; }
    if (errs.length) {
      e.passed = false;
      for (const x of errs) e.violations.push({ tool: "format", rule: `ktlint:${x.rule}`, line: x.line, message: x.message });
      e.violations.push({ tool: "format", rule: "ktlint", line: null, message: `고치기: ${fixCmd(f.rel)}` });
      continue;
    }
    const line = canaryLine(f.text);
    if (proving.includes(f) && res.errorsOf("canary", f.rel).some((x) => x.line >= line)) e.ran.push({ kind: "format", rule: "ktlint", ...(dir === null ? {} : { baseline: true }) });
  }
}

/** gjf 출력 — stdout = 바뀔 파일 · stderr `<파일>:줄:칸: error: …` = 문법 오류. */
function gjfOutcome(r, base, inputs) {
  const failed = spawnFailure(r);
  if (failed) return { error: failed };
  const listed = String(r.stdout || "").split("\n").filter(Boolean).map((l) => [path.resolve(base, l.trim()), true]);
  const errs = [];
  for (const l of String(r.stderr || "").split("\n")) {
    const m = /^(.+?):(\d+):(\d+): error: (.*)$/.exec(l);
    if (m) errs.push([path.resolve(base, m[1]), { line: m[2], column: m[3], message: m[4] }]);
  }
  if (r.status !== 0 && !listed.length && !errs.length) return { error: `exit ${r.status}${r.stderr ? ` · ${firstLine(r.stderr)}` : ""}` };
  const changed = matchReport(listed, inputs);
  if (changed.error) return changed;
  const errors = matchReport(errs.reverse(), inputs); // 뒤집어 넣어 파일마다 첫 오류가 남음
  if (errors.error) return errors;
  return { changed, errors, anyError: errs.length > 0 };
}

/** gjf 한 번 — style 마다 따로(--aosp 는 실행 단위 플래그). @returns {{outcome, after: string[]}} */
function gjfRun(root, cmd, style, files, mode) {
  const m = mirror(root, files.map((f) => ({ rel: f.rel, text: f.text, tree: "real" })));
  try {
    const flags = [...(style === "aosp" ? ["--aosp"] : []), ...(mode === "fix" ? ["--replace"] : ["--dry-run", "--set-exit-if-changed"])];
    const r = runTool(cmd, [...flags, ...files.map((f) => m.at("real", f.rel))], m.base);
    const outcome = gjfOutcome(r, m.base, files.map((f) => m.at("real", f.rel)));
    return { outcome, at: (rel) => m.at("real", rel), after: files.map((f) => fs.readFileSync(m.at("real", f.rel), "utf8")) };
  } finally {
    fs.rmSync(m.base, { recursive: true, force: true });
  }
}

const byStyle = (root, files) => {
  const g = { google: [], aosp: [] };
  for (const f of files) g[javaStyle(root, f.rel)].push(f);
  return Object.entries(g).filter(([, list]) => list.length);
};

function judgeGjf(root, files, entries, proof, fixCmd) {
  const cmd = files.length && usable("java", files, entries);
  if (!cmd) return;
  for (const [style, group] of byStyle(root, files)) {
    const { outcome, at } = gjfRun(root, cmd, style, group, "check");
    const anyError = !outcome.error && outcome.anyError;
    for (const f of group) {
      const e = entries[f.rel];
      if (outcome.error) { fail(e, `google-java-format 실행 실패(${outcome.error})`); continue; }
      const bad = outcome.errors.get(at(f.rel));
      if (bad) { fail(e, syntaxText("google-java-format", bad)); continue; }
      if (outcome.changed.get(at(f.rel))) {
        e.passed = false;
        e.violations.push({ tool: "format", rule: "google-java-format", line: null, message: `포맷 안 맞음(${STYLE_NAME[style]}) — 고치기: ${fixCmd(f.rel)}` });
        continue;
      }
      if (proof && !anyError) e.ran.push({ kind: "format", rule: "google-java-format", config: style }); // 같은 실행에 오류가 있으면 나머지 증명은 보류
    }
  }
}

/** 판정 — files 중 kotlin·java 만 · 결과는 entries 에(run.cjs judgeFiles 가 부름). */
function formatJvm(root, files, entries, proof, fixCmd) {
  judgeKtlint(root, files.filter((f) => f.lang === "kotlin"), entries, proof, fixCmd);
  judgeGjf(root, files.filter((f) => f.lang === "java"), entries, proof, fixCmd);
}

// ── 고치기(--fix-format) ─────────────────────────────────────────────────────

function fixKotlin(root, rels, out) {
  if (!rels.length) return;
  const p = prepare("ktlint");
  if (p.missing) { for (const rel of rels) out.errors.push(`${rel}: ${p.missing} 없음`); return; }
  for (const [dir, group] of groupBy(rels, (rel) => nearestDir(root, rel, KT_BASELINE))) fixKotlinGroup(root, p, group, out, dir);
}

function fixKotlinGroup(root, p, rels, out, dir) {
  const texts = rels.map((rel) => ({ rel, text: fs.readFileSync(path.join(root, rel), "utf8") }));
  const items = [...texts.map((t) => ({ ...t, tree: "real" })), ...texts.map((t) => ({ rel: t.rel, text: withCanary(t.text), tree: "canary" }))];
  const res = ktlintRun(root, p.cmd, items, true, dir);
  if (res.error) { for (const rel of rels) out.errors.push(`${rel}: ktlint 실행 실패(${res.error})`); return; }
  for (const t of texts) {
    const real = res.after.find((a) => a.tree === "real" && a.rel === t.rel);
    const canary = res.after.find((a) => a.tree === "canary" && a.rel === t.rel);
    // 카나리 줄이 안 고쳐짐 = ktlint 가 이 파일을 건너뜀(ktlint_standard = disabled 등)
    if (real.out === t.text && canary.out === withCanary(t.text)) { out.skipped.push(t.rel); continue; }
    if (real.out !== t.text) fs.writeFileSync(path.join(root, t.rel), real.out);
    const left = res.errorsOf("real", t.rel);
    const bad = syntaxError(left);
    if (bad) out.errors.push(`${t.rel}: ${syntaxText("ktlint", bad)}`);
    else if (left.length) out.errors.push(`${t.rel}: 고친 뒤에도 남은 위반 ${left.length}건 — ${left[0].line}줄 ${left[0].rule}(자동 고침 안 됨 · 손으로)`);
    else out.fixed.push(t.rel);
  }
}

function fixJava(root, rels, out) {
  const p = prepare("google-java-format");
  if (p.missing) { for (const rel of rels) out.errors.push(`${rel}: ${p.missing} 없음`); return; }
  const files = rels.map((rel) => ({ rel, text: fs.readFileSync(path.join(root, rel), "utf8") }));
  for (const [style, group] of byStyle(root, files)) {
    const { outcome, at, after } = gjfRun(root, p.cmd, style, group, "fix");
    group.forEach((f, i) => {
      if (outcome.error) { out.errors.push(`${f.rel}: google-java-format 실행 실패(${outcome.error})`); return; }
      const bad = outcome.errors.get(at(f.rel));
      if (bad) { out.errors.push(`${f.rel}: ${syntaxText("google-java-format", bad)}`); return; }
      if (after[i] !== f.text) fs.writeFileSync(path.join(root, f.rel), after[i]);
      out.fixed.push(f.rel);
    });
  }
}

/** 고치기 — rels(레포 상대 · 있는 파일 · 링크 아님)를 판정과 같은 설정으로 · out 에 fixed·skipped·errors 를 더함. */
function fixJvm(root, rels, out, langOf) {
  fixKotlin(root, rels.filter((r) => langOf(r) === "kotlin"), out);
  fixJava(root, rels.filter((r) => langOf(r) === "java"), out);
}

module.exports = { KT_BASELINE, matchReport, fail, mirror, nearestDir, groupBy, prepare, runTool, spawnFailure, firstLine, canaryLine, formatJvm, fixJvm, editorconfigOf, parseEditorconfig, sectionMatches, javaStyle, ktlintSuppressed, rootedEditorconfig };
