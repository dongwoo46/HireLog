"use strict";
/**
 * devkit arch 읽기·풀기 — import 파싱(Python·TS·Java·Kotlin)과 대상 파일 풀기 · git 트리 읽기. 판정은 staged.cjs.
 *
 * 판정 단위 = 파일 → 대상 간선(줄 아님) — import 줄 이동·재포맷은 새 의존이 아님.
 * 새 것 판정 = 바뀐 파일의 스테이징 내용과 HEAD 내용을 «스테이징한 선언» 하나로 함께 재서 HEAD 쪽에 없던 위반만(D1 · 계획 결정 5c:
 *   선언만 바꾼 커밋은 안 막힘). 이름 바꾼 대상은 옛 경로를 새 경로로 옮겨 대조.
 * 읽는 자리 = git 인덱스(커밋될 내용) · HEAD — 작업트리는 안 봄.
 * 선언 없음 = AR0 만(새 순환 · 진입점 역참조) · 백엔드 파일만(Python 전부 · TS 는 선언 루트 안이거나 가까운 package.json 에 서버 프레임워크 ·
 *   Java·Kotlin 은 선언 루트 안이거나 조상 빌드 파일(build.gradle(.kts)·pom.xml)에 서버 프레임워크 — Android 앱 제외).
 * 못 푼 import = 미판정(막지도 통과로 세지도 않고 보고 · 계획 결정 8) · 시험 파일 = 판정 밖.
 * Java·Kotlin 풀기(계획 결정 16) = 소스 루트(src/main/kotlin·src/main/java · 파일 package 선언에서 거꾸로 구한 루트) 아래 경로.
 *   클래스 이름 ≠ 파일 이름(한 파일 여러 클래스 · 최상위 함수 · 와일드카드 · 빌드 때 생기는 클래스) = 패키지로만 찾음 → 간선 없음 · 층 판정은 import 하나마다(staged.factsOf)
 *   import 없는 같은 패키지 참조·완전한 이름 직접 사용은 못 봄(CI export 몫).
 * JVM 서버 표지 = Spring Boot·Ktor 서버(io.ktor.plugin·ktor-server)·Micronaut·Quarkus(조상 빌드 파일 어디든) · Android 표지 = 모듈 자신의 빌드 파일의 적용 자리만(apply false 항목 뺌).
 * 예외 = 그 import 문 줄의 `devkit-arch: allow <이유>` — 이유 없으면 AR4 위반(계획 결정 9).
 * 자립 모듈 — lint-sync 가 소비 레포 .devkit/lint/arch/ 로 복사(devkit tools/ require 금지).
 */
const path = require("path");
const { spawnSync } = require("child_process");
const D = require("./decl.cjs");

const PY_EXT = [".py"];
const TS_EXT = D.LANGS.typescript;
const JVM_EXT = [".java", ".kt"];
/** 순환 그래프를 짓는 소스 파일 상한 — 넘으면 순환 판정을 «확인 못 함»으로 알림 */
const MAX_GRAPH_FILES = 20000;
/** 서버 프레임워크 — 선언 안 한 TS 파일을 백엔드로 볼 근거(가까운 package.json 의존) */
const TS_BACKEND_DEPS = ["@nestjs/core", "express", "fastify", "koa", "hono", "@hapi/hapi", "restify", "@adonisjs/core"];
/** 진입점 파일 이름(확장자 뺌) */
const PY_ENTRY_NAMES = new Set(["main", "__main__", "asgi", "wsgi", "manage"]);
const TS_ENTRY_NAMES = new Set(["main", "server"]);
const PY_APP_OBJECT = /^app\s*(?::\s*[\w.]+\s*)?=\s*(?:FastAPI|Flask|Starlette|Quart|Sanic|Litestar)\s*\(/m;
const TS_APP_OBJECT = /\bNestFactory\.create\s*\(/;
const JVM_ENTRY = /@SpringBootApplication\b|^\s*fun\s+main\s*\(|\bstatic\s+void\s+main\s*\(/m;
/** 서버 프레임워크 표지 — 선언 안 한 Java·Kotlin 파일을 백엔드로 볼 근거(조상 빌드 파일 글) · Ktor 는 서버 쪽만(io.ktor 전체면 Android·KMP 의 ktor-client 가 걸리던 리뷰 패널 1회차 P-09) */
const JVM_BACKEND_MARKS = ["org.springframework.boot", "spring-boot", "io.ktor.plugin", "ktor-server", "io.micronaut", "io.quarkus"];
/** Android 플러그인 적용 — 모듈 자신의 빌드 파일에 있으면 서버 표지가 있어도 백엔드 아님(루트가 Spring 인 레포의 Android 모듈 · jvmAndroidApplied) */
const JVM_ANDROID_ID = /\bid\s*\(?\s*["']com\.android\.(application|library)["']/;
/** 버전 카탈로그 alias — libs.plugins.android.application · androidApplication · android-library 꼴(4a Q4-01) */
const JVM_ANDROID_ALIAS = /\balias\s*\(\s*libs\.plugins\.android[.\-_]?(application|library|app|lib)\b/i;
/** `apply plugin:` 뒤 값 — 맨 앞 칸 자리는 bare 로 찾고 값은 code 에서(bare 의 빈칸은 비운 문자열이라 값 쪽에서 건너뜀) */
const JVM_ANDROID_PLUGIN_STR = /^\s*["']com\.android\.(application|library)["']/;
/** 플러그인 선언만 하고 이 빌드엔 적용하지 않는 줄 — Kotlin DSL `apply false` · Groovy `apply false` · `apply(false)` */
const JVM_APPLY_FALSE = /\bapply\s*\(?\s*false\b/;
const JVM_BUILD_FILES = ["build.gradle.kts", "build.gradle", "pom.xml"];
const JVM_SRC_ROOT = /(^|\/)src\/main\/(kotlin|java)$/;
/** 시험 경로 — devkit tools/test-path.js 와 같은 관례(자립 모듈이라 사본) */
const TEST_FILE = /(^|[\\/])(tests?|__tests__|spec)[\\/]|\.(test|spec)\.[cm]?[jt]sx?$|(^|[\\/])(test_[^\\/]+|conftest)\.py$|_test\.(py|go)$|_spec\.rb$/i;
const ALLOW = /devkit-arch:\s*allow\b([^\n]*)/;

const extOf = (rel) => path.posix.extname(rel).toLowerCase();
const langOf = (rel) => (PY_EXT.includes(extOf(rel)) ? "python" : TS_EXT.includes(extOf(rel)) ? "typescript" : JVM_EXT.includes(extOf(rel)) ? "jvm" : null);
const isTest = (rel) => TEST_FILE.test(rel);
const stem = (rel) => path.posix.basename(rel).replace(/\.[^.]+$/, "");

// ── 글 지우기(주석·문자열) — 줄 수는 그대로 ──────────────────────────────

const blank = (s) => s.replace(/[^\n]/g, " ");

/** 파이썬 — 주석과 문자열(삼중 따옴표 포함)을 공백으로 */
function blankPy(text) {
  let out = "";
  let i = 0;
  const t = String(text);
  while (i < t.length) {
    const ch = t[i];
    if (ch === "#") { const e = t.indexOf("\n", i); const end = e < 0 ? t.length : e; out += blank(t.slice(i, end)); i = end; continue; }
    if (ch !== "'" && ch !== '"') { out += ch; i++; continue; }
    const q = t.startsWith(ch.repeat(3), i) ? ch.repeat(3) : ch;
    let j = i + q.length;
    while (j < t.length && !t.startsWith(q, j) && !(q.length === 1 && t[j] === "\n")) j += t[j] === "\\" ? 2 : 1;
    const end = Math.min(t.length, t.startsWith(q, j) ? j + q.length : j);
    out += blank(t.slice(i, end));
    i = end;
  }
  return out;
}

const REGEX_PREV = /[(,=:[!&|?{};+\-*%<>~^]$/;

/** JS·TS — 주석을 공백으로 · strings=true 면 문자열·템플릿·정규식 글도 공백으로 */
function blankJs(text, strings = false) {
  let out = "";
  let i = 0;
  const t = String(text);
  const skip = (end) => { out += strings ? blank(t.slice(i, end)) : t.slice(i, end); i = end; };
  while (i < t.length) {
    const ch = t[i];
    if (ch === "/" && t[i + 1] === "/") { const e = t.indexOf("\n", i); const end = e < 0 ? t.length : e; out += blank(t.slice(i, end)); i = end; continue; }
    if (ch === "/" && t[i + 1] === "*") { const e = t.indexOf("*/", i + 2); const end = e < 0 ? t.length : e + 2; out += blank(t.slice(i, end)); i = end; continue; }
    if (ch === "'" || ch === '"' || ch === "`") { skip(stringEnd(t, i, ch)); continue; }
    if (ch === "/" && REGEX_PREV.test(out.trimEnd() || "(")) { skip(regexEnd(t, i)); continue; }
    out += ch;
    i++;
  }
  return out;
}

function stringEnd(t, i, q) {
  let j = i + 1;
  while (j < t.length && t[j] !== q && !(q !== "`" && t[j] === "\n")) j += t[j] === "\\" ? 2 : 1;
  return Math.min(t.length, j + 1);
}

function regexEnd(t, i) {
  let j = i + 1;
  let cls = false;
  while (j < t.length && t[j] !== "\n") {
    if (t[j] === "\\") { j += 2; continue; }
    if (t[j] === "[") cls = true;
    else if (t[j] === "]") cls = false;
    else if (t[j] === "/" && !cls) return j + 1;
    j++;
  }
  return j;
}

// ── 파싱 ────────────────────────────────────────────────────────────────

/** 이어지는 줄 모으기 — 열린 괄호가 닫히거나 끝 `\` 가 없을 때까지 · @returns {{ body, end }} end = 마지막 줄 번호(0부터) */
function gatherPy(lines, i, first) {
  let body = first;
  let end = i;
  const open = () => (body.match(/\(/g) || []).length > (body.match(/\)/g) || []).length;
  while (end + 1 < lines.length && (open() || /\\\s*$/.test(body))) { end++; body = body.replace(/\\\s*$/, " ") + " " + lines[end]; }
  return { body, end };
}

/**
 * 파이썬 import 문 → [{ line, endLine, module, level, names, typeOnly }] · line 은 1부터
 * names = from-import 의 이름(import 문은 없음) · typeOnly = `if TYPE_CHECKING:` 블록 안
 */
function pyImports(text) {
  const lines = blankPy(text).split("\n");
  const out = [];
  let tcIndent = null;
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    if (!line.trim()) continue;
    const indent = line.length - line.trimStart().length;
    if (tcIndent !== null && indent <= tcIndent) tcIndent = null;
    if (/^\s*if\s+(?:typing\.)?TYPE_CHECKING\s*:\s*$/.test(line)) { tcIndent = indent; continue; }
    const m = line.match(/^\s*(?:from\s+(\.*)([\w.]*)\s+import\b(.*)|import\s+(.*))$/);
    if (!m) continue;
    const { body, end } = gatherPy(lines, i, m[3] !== undefined ? m[3] : m[4]);
    const base = { line: i + 1, endLine: end + 1, typeOnly: tcIndent !== null };
    const parts = body.replace(/[()\\]/g, " ").split(",").map((s) => s.trim().split(/\s+as\s+/)[0].trim()).filter(Boolean);
    if (m[3] !== undefined) out.push({ ...base, module: m[2], level: m[1].length, names: parts });
    else for (const p of parts) out.push({ ...base, module: p, level: 0 });
    i = end;
  }
  return out;
}

/** 글 위치 → 줄 번호(1부터) 계산기 */
function lineIndex(text) {
  const starts = [0];
  for (let i = 0; i < text.length; i++) if (text[i] === "\n") starts.push(i + 1);
  return (pos) => {
    let lo = 0, hi = starts.length - 1;
    while (lo < hi) { const mid = (lo + hi + 1) >> 1; if (starts[mid] <= pos) lo = mid; else hi = mid - 1; }
    return lo + 1;
  };
}

const TS_FROM = /(^|[^\w$.])(import|export)(\s+type)?\s+([^;'"`()]*?)\bfrom\s*(['"])([^'"\n]+)\5/g;
const TS_SIDE = /(^|[^\w$.])import\s*(['"])([^'"\n]+)\2/g;
const TS_CALL = /(^|[^\w$.])(import|require)\s*\(\s*/g;
const TS_LITERAL = /^(?:(['"])([^'"\n]+)\1|`([^`$\n]+)`)\s*[,)]/;

/**
 * TS·JS import → { imports: [{ line, endLine, spec, typeOnly }], undecided: [{ line, spec, why }] }
 * 동적 import·require 의 인자가 글자 상수가 아니면 미판정. 문자열 속 import 글자는 무시(키워드 자리가 문자열이면 건너뜀).
 */
function tsImports(text) {
  const b = blankJs(text);
  const bare = blankJs(text, true);
  const at = lineIndex(b);
  const imports = [];
  const undecided = [];
  const live = (idx, kw) => bare.startsWith(kw, idx);
  for (const m of b.matchAll(TS_FROM)) {
    const kwAt = m.index + m[1].length;
    if (!live(kwAt, m[2])) continue;
    const specAt = m.index + m[0].length - m[6].length - 1;
    imports.push({ line: at(specAt), startLine: at(kwAt), spec: m[6], typeOnly: !!m[3] });
  }
  for (const m of b.matchAll(TS_SIDE)) {
    const kwAt = m.index + m[1].length;
    if (live(kwAt, "import")) imports.push({ line: at(kwAt), startLine: at(kwAt), spec: m[3], typeOnly: false });
  }
  for (const m of b.matchAll(TS_CALL)) {
    const kwAt = m.index + m[1].length;
    if (!live(kwAt, m[2])) continue;
    const lit = b.slice(m.index + m[0].length).match(TS_LITERAL);
    if (lit) imports.push({ line: at(kwAt), startLine: at(kwAt), spec: lit[2] || lit[3], typeOnly: false });
    else undecided.push({ line: at(kwAt), spec: `${m[2]}(…)`, why: "인자가 글자 상수가 아님" });
  }
  imports.sort((x, y) => x.line - y.line);
  return { imports: imports.map((x) => ({ line: x.line, endLine: x.line, startLine: x.startLine, spec: x.spec, typeOnly: x.typeOnly })), undecided };
}

/** Java·Kotlin — 주석과 문자열(삼중 따옴표 원문 문자열 · 글자 상수 포함)을 공백으로 · 역따옴표 이름은 그대로 */
function blankJvm(text) {
  let out = "";
  let i = 0;
  const t = String(text);
  const take = (end) => { out += blank(t.slice(i, end)); i = end; };
  while (i < t.length) {
    const ch = t[i];
    if (ch === "/" && t[i + 1] === "/") { const e = t.indexOf("\n", i); take(e < 0 ? t.length : e); continue; }
    if (ch === "/" && t[i + 1] === "*") { const e = t.indexOf("*/", i + 2); take(e < 0 ? t.length : e + 2); continue; }
    if (t.startsWith('"""', i)) { const e = t.indexOf('"""', i + 3); take(e < 0 ? t.length : e + 3); continue; }
    if (ch === '"' || ch === "'") { take(stringEnd(t, i, ch)); continue; }
    out += ch;
    i++;
  }
  return out;
}

const JVM_IMPORT = /^\s*import\s+(static\s+)?([\w$`]+(?:\s*\.\s*[\w$`]+)*)(\s*\.\s*\*)?(?:\s+as\s+[\w$`]+)?\s*;?\s*$/;

/**
 * Java·Kotlin import → { pkg, imports: [{ line, endLine, name, wildcard }] } · name = 점 경로(역따옴표·`.*` 뺌)
 * pkg = 파일의 package 선언(없으면 "")
 */
function jvmImportsOf(text) {
  const lines = blankJvm(text).split("\n");
  const imports = [];
  let pkg = "";
  lines.forEach((line, i) => {
    const p = !pkg && line.match(/^\s*package\s+([\w$`.\s]+?)\s*;?\s*$/);
    if (p) { pkg = p[1].replace(/[`\s]/g, ""); return; }
    const m = line.match(JVM_IMPORT);
    if (m) imports.push({ line: i + 1, endLine: i + 1, name: m[2].replace(/[`\s]/g, ""), wildcard: !!m[3] });
  });
  return { pkg, imports };
}
const jvmImports = (text) => jvmImportsOf(text).imports;

// ── git 읽기 ────────────────────────────────────────────────────────────

/**
 * git 이 못 읽거나 실패했음 — 판정 본체의 코드 버그(TypeError 등)와 가르는 종류(리뷰 e7959a227edd)
 *   scanRepo·stagedCheck 는 이 종류만 «git 을 못 읽어 확인 못 함»(exit 2)으로 바꾸고 나머지는 원인째 던짐
 */
class GitReadError extends Error {
  constructor(message) { super(message); this.name = "GitReadError"; }
}

function git(root, args, input) {
  const r = spawnSync("git", ["-c", "core.quotePath=false", ...args], { cwd: root, input, maxBuffer: 1024 * 1024 * 1024 });
  if (r.status !== 0) throw new GitReadError(`git ${args.join(" ")}: ${String(r.stderr).trim()}`);
  return r.stdout;
}

/**
 * 오브젝트 이름(sha 또는 :경로) 여럿 → Map<이름, 글> · 객체를 못 읽으면 던짐(리뷰 4fe243e059f2)
 *   부르는 쪽은 트리 목록에서 얻은 sha 만 넘김 — 목록에 있는데 객체가 없음 = 파일이 없는 게 아니라 못 읽는 상태(손상 · 불완전 fetch) ·
 *   null(없음)로 돌려주면 빈 글로 이어져 base 위반을 잘못 재거나 바뀐 파일을 훑지 않은 채 통과함
 */
function catBatch(root, names) {
  const out = new Map();
  if (!names.length) return out;
  const buf = git(root, ["cat-file", "--batch"], names.join("\n") + "\n");
  let pos = 0;
  for (const name of names) {
    const nl = buf.indexOf(10, pos);
    const head = buf.subarray(pos, nl).toString("utf8");
    pos = nl + 1;
    if (/ missing$| ambiguous$/.test(head)) throw new GitReadError(`git 객체를 못 읽음(${head})`);
    const size = Number(head.split(" ")[2]);
    out.set(name, buf.subarray(pos, pos + size).toString("utf8"));
    pos += size + 1;
  }
  return out;
}

/**
 * 파일(blob)인 항목의 mode — 인덱스 목록과 커밋 목록이 한 정의로 거름(리뷰 PR #2622 C-01)
 *   서브모듈 gitlink(160000) = 이 레포 객체 저장소에 없는 커밋 sha · 파일 목록에 섞이면 catBatch 읽기 실패 → 판정 exit 2
 */
const isBlobMode = (mode) => mode === "100644" || mode === "100755" || mode === "120000";

/** 트리 파일 목록 → Map<경로, sha> · which = "index" | 커밋(HEAD·base sha 등 · scan 의 옛 그래프) · 그 커밋이 없으면 빈 Map(있는지는 부르는 쪽이 가림) */
function treeFiles(root, which) {
  const out = new Map();
  if (which === "index") {
    for (const rec of git(root, ["ls-files", "-s", "-z"]).toString("utf8").split("\0")) {
      const m = rec.match(/^(\d+) ([0-9a-f]+) (\d)\t(.+)$/);
      if (m && m[3] === "0" && isBlobMode(m[1])) out.set(m[4], m[2]);
    }
    return out;
  }
  try { git(root, ["rev-parse", "--verify", "-q", `${which}^{commit}`]); } catch { return out; }
  for (const rec of git(root, ["ls-tree", "-r", "-z", which]).toString("utf8").split("\0")) {
    const m = rec.match(/^(\d+) \w+ ([0-9a-f]+)\t(.+)$/);
    if (m && isBlobMode(m[1])) out.set(m[3], m[2]);
  }
  return out;
}

/** 스테이징 diff → { touched: [{ rel, from }], renames: Map<옛, 새> } · from = HEAD 쪽 경로(새 파일은 null) */
function stagedChanges(root, hasHead) {
  const args = hasHead ? ["diff", "--cached", "--name-status", "-z", "-M", "--diff-filter=ACMR"] : ["ls-files", "-z"];
  const recs = git(root, args).toString("utf8").split("\0").filter(Boolean);
  if (!hasHead) return { touched: recs.map((rel) => ({ rel, from: null })), renames: new Map() };
  return parseNameStatus(recs);
}

/** PR 범위 — 머지 기준점(since 와 HEAD 의 공통 조상)과 HEAD 사이에 바뀐 파일. 기준점·공통 조상을 못 읽으면 GitReadError. */
function rangeChanges(root, since) {
  const mb = git(root, ["merge-base", since, "HEAD"]).toString("utf8").trim();
  const recs = git(root, ["diff", "--name-status", "-z", "-M", "--diff-filter=ACMR", mb, "HEAD"]).toString("utf8").split("\0").filter(Boolean);
  return { mergeBase: mb, ...parseNameStatus(recs) };
}

/** `--name-status -z` 토막 → 바뀐 파일(이름 바뀜은 옛 경로까지). */
function parseNameStatus(recs) {
  const touched = [];
  const renames = new Map();
  for (let i = 0; i < recs.length; ) {
    const code = recs[i];
    if (/^[RC]/.test(code)) { touched.push({ rel: recs[i + 2], from: recs[i + 1] }); if (code[0] === "R") renames.set(recs[i + 1], recs[i + 2]); i += 3; continue; }
    touched.push({ rel: recs[i + 1], from: code === "A" ? null : recs[i + 1] });
    i += 2;
  }
  return { touched, renames };
}

// ── 트리 맥락(파일 목록 · 글 · 설정 캐시) ────────────────────────────────

function makeTree(root, files) {
  const dirs = new Set([""]);
  for (const f of files.keys()) for (let d = path.posix.dirname(f); d !== "." && !dirs.has(d); d = path.posix.dirname(d)) dirs.add(d);
  const texts = new Map();
  const tree = {
    files, dirs, cache: new Map(),
    has: (rel) => files.has(rel),
    text(rel) {
      const sha = files.get(rel);
      if (!sha) return null;
      if (!texts.has(sha)) texts.set(sha, catBatch(root, [sha]).get(sha));
      return texts.get(sha);
    },
    prefetch(rels) {
      const want = [...new Set(rels.map((r) => files.get(r)).filter((s) => s && !texts.has(s)))];
      for (const [sha, t] of catBatch(root, want)) texts.set(sha, t);
    },
  };
  return tree;
}

const memo = (tree, key, fn) => { if (!tree.cache.has(key)) tree.cache.set(key, fn()); return tree.cache.get(key); };

// ── 풀기: 파이썬 ────────────────────────────────────────────────────────

const join = (...p) => path.posix.normalize(path.posix.join(...p)).replace(/^\.\/?/, "").replace(/\/$/, "");

/** 점 경로 → 모듈 파일(x.py · x/__init__.py) · 폴더만 있으면 "ns"(이름공간 패키지) · 없으면 null */
function pyModule(tree, dir, dotted) {
  const p = join(dir, dotted.split(".").join("/"));
  if (tree.has(`${p}.py`)) return `${p}.py`;
  if (tree.has(`${p}/__init__.py`)) return `${p}/__init__.py`;
  return tree.dirs.has(p) && p !== "" ? "ns" : null;
}

const dirOf = (p) => (path.posix.dirname(p) === "." ? "" : path.posix.dirname(p));

/** 이 파일의 절대 import 기준 폴더 후보 — 정규 패키지면 최상위 패키지의 부모와 레포 루트 · 이름공간이면 조상 폴더 전부(가까운 것부터) */
function pySearchDirs(tree, rel) {
  return memo(tree, `py-dirs:${rel}`, () => {
    const d = dirOf(rel);
    if (!tree.has(join(d, "__init__.py"))) {
      const out = [d];
      for (let a = d; a !== ""; a = dirOf(a)) out.push(dirOf(a));
      return out;
    }
    let top = d;
    while (top !== "" && tree.has(join(dirOf(top), "__init__.py")) && dirOf(top) !== "") top = dirOf(top);
    return dirOf(top) === "" ? [""] : [dirOf(top), ""];
  });
}

/** 선언 루트의 package 로 시작하는 점 경로 → 그 루트 폴더 기준 상대 점 경로 · 아니면 null */
function declPackage(decl, dotted) {
  for (const root of (decl && decl.roots) || []) {
    if (root.language !== "python") continue;
    const pkg = root.package || path.posix.basename(D.normRoot(root.path));
    if (dotted === pkg) return { dir: D.normRoot(root.path), rest: "" };
    if (dotted.startsWith(pkg + ".")) return { dir: D.normRoot(root.path), rest: dotted.slice(pkg.length + 1) };
  }
  return null;
}

/** 한 점 경로를 모듈 파일로 — { file } | { ns } | { internal } (안쪽처럼 보이는데 못 품) | null(외부) */
function pyFind(tree, decl, rel, dotted) {
  const dp = declPackage(decl, dotted);
  if (dp) {
    const hit = dp.rest ? pyModule(tree, dp.dir, dp.rest) : (tree.has(`${dp.dir}/__init__.py`) ? `${dp.dir}/__init__.py` : "ns");
    return hit === "ns" ? { ns: true } : hit ? { file: hit } : { internal: true };
  }
  const top = dotted.split(".")[0];
  let internal = false;
  for (const dir of pySearchDirs(tree, rel)) {
    const hit = pyModule(tree, dir, dotted);
    if (hit === "ns") return { ns: true };
    if (hit) return { file: hit };
    if (pyModule(tree, dir, top)) internal = true;
  }
  return internal ? { internal: true } : null;
}

/** 파이썬 import 하나 → 대상들 [{ file } | { ext } | { undecided }] */
function resolvePy(tree, decl, rel, imp) {
  const spec = ".".repeat(imp.level) + imp.module;
  if (imp.level > 0) {
    let base = dirOf(rel);
    for (let k = 1; k < imp.level; k++) { if (!base) return [{ undecided: spec }]; base = dirOf(base); }
    const modDir = imp.module ? join(base, imp.module.split(".").join("/")) : base;
    return pyFromTargets(imp.names, (name) => pyModule(tree, modDir, name), () => (imp.module ? pyModule(tree, base, imp.module) : tree.has(join(base, "__init__.py")) ? join(base, "__init__.py") : "ns"), spec);
  }
  if (!imp.names) {
    const f = pyFind(tree, decl, rel, imp.module);
    return [f === null ? { ext: imp.module } : f.file ? { file: f.file } : f.ns ? { skip: true } : { undecided: spec }];
  }
  const whole = pyFind(tree, decl, rel, imp.module);
  if (whole === null) return [{ ext: imp.module }];
  return pyFromTargets(imp.names, (name) => { const f = pyFind(tree, decl, rel, `${imp.module}.${name}`); return f && f.file ? f.file : null; }, () => (whole.file ? whole.file : whole.ns ? "ns" : null), spec);
}

/** from-import 이름마다 하위 모듈 → 없으면 그 패키지 자체 */
function pyFromTargets(names, sub, self, spec) {
  const out = [];
  for (const name of names || []) {
    const s = name === "*" ? null : sub(name);
    const hit = s && s !== "ns" ? s : self();
    out.push(hit === "ns" ? { skip: true } : hit ? { file: hit } : { undecided: spec });
  }
  return out;
}

// ── 풀기: TS ────────────────────────────────────────────────────────────

const JS_TO_TS = { ".js": [".ts", ".tsx"], ".jsx": [".tsx"], ".mjs": [".mts"], ".cjs": [".cts"] };

/** 경로 → 실제 파일(확장자 보충 · .js → .ts · 폴더 index) · 없으면 null */
function tsFile(tree, p) {
  if (tree.has(p)) return p;
  for (const e of TS_EXT) if (tree.has(p + e)) return p + e;
  const e = extOf(p);
  for (const alt of JS_TO_TS[e] || []) if (tree.has(p.slice(0, -e.length) + alt)) return p.slice(0, -e.length) + alt;
  for (const ext of TS_EXT) if (tree.has(`${p}/index${ext}`)) return `${p}/index${ext}`;
  if (tree.has(`${p}.d.ts`)) return `${p}.d.ts`;
  return null;
}

/** JSONC(주석·끝 쉼표) 읽기 · 실패 null */
function readJsonc(text) {
  if (text === null) return null;
  try { return JSON.parse(blankJs(text).replace(/,(\s*[}\]])/g, "$1")); } catch { return null; }
}

/** 가까운 tsconfig·jsconfig → { pathsBase, paths, baseUrl } | { error } | null · extends 는 상대 경로만 따라감 */
function tsConfigFor(tree, rel) {
  for (let d = path.posix.dirname(rel); ; d = path.posix.dirname(d)) {
    const dir = d === "." ? "" : d;
    const name = ["tsconfig.json", "jsconfig.json"].map((n) => join(dir, n)).find((p) => tree.has(p));
    if (name) return memo(tree, `tscfg:${name}`, () => loadTsConfig(tree, name, 0));
    if (dir === "") return null;
  }
}

function loadTsConfig(tree, file, depth) {
  const cfg = readJsonc(tree.text(file));
  if (!cfg) return { error: `${file} 을 못 읽음` };
  const dir = path.posix.dirname(file) === "." ? "" : path.posix.dirname(file);
  const co = cfg.compilerOptions || {};
  let parent = {};
  if (typeof cfg.extends === "string" && cfg.extends.startsWith(".") && depth < 5) {
    const p = join(dir, cfg.extends.endsWith(".json") ? cfg.extends : `${cfg.extends}.json`);
    parent = tree.has(p) ? loadTsConfig(tree, p, depth + 1) : { error: `${p} 없음` };
    if (parent.error) return parent;
  }
  const baseUrl = co.baseUrl !== undefined ? join(dir, co.baseUrl) : parent.baseUrl;
  if (!co.paths) return { ...parent, baseUrl, pathsBase: parent.pathsBase !== undefined ? parent.pathsBase : baseUrl };
  return { baseUrl, paths: co.paths, pathsBase: co.baseUrl !== undefined ? baseUrl : dir };
}

/** paths 패턴 하나에 맞으면 별표 자리 글 · 아니면 null */
function matchPattern(pat, spec) {
  const star = pat.indexOf("*");
  if (star < 0) return pat === spec ? "" : null;
  const pre = pat.slice(0, star), post = pat.slice(star + 1);
  return spec.startsWith(pre) && spec.endsWith(post) && spec.length >= pre.length + post.length ? spec.slice(pre.length, spec.length - post.length) : null;
}

const pkgName = (spec) => { const s = spec.replace(/^node:/, "").split("/"); return spec.startsWith("@") ? s.slice(0, 2).join("/") : s[0]; };

/** TS import 하나 → { file } | { ext } | { undecided } */
function resolveTs(tree, rel, spec) {
  const dir = path.posix.dirname(rel) === "." ? "" : path.posix.dirname(rel);
  if (spec.startsWith(".")) { const f = tsFile(tree, join(dir, spec)); return f ? { file: f } : { undecided: spec }; }
  if (spec.startsWith("/")) return { undecided: spec };
  const cfg = tsConfigFor(tree, rel);
  if (cfg && !cfg.error && cfg.paths) {
    for (const [pat, targets] of Object.entries(cfg.paths)) {
      const cap = matchPattern(pat, spec);
      if (cap === null) continue;
      for (const t of targets || []) { const f = tsFile(tree, join(cfg.pathsBase || "", String(t).replace("*", cap))); if (f) return { file: f }; }
      return { undecided: spec };
    }
  }
  if (cfg && !cfg.error && cfg.baseUrl !== undefined) { const f = tsFile(tree, join(cfg.baseUrl, spec)); if (f) return { file: f }; }
  return /^(@\/|~|#)/.test(spec) ? { undecided: spec } : { ext: pkgName(spec) };
}

// ── 풀기: Java·Kotlin ───────────────────────────────────────────────────

const isJvmSrc = (rel) => JVM_EXT.includes(extOf(rel)) && !isTest(rel);

/** 폴더 → 바로 아래 Java·Kotlin 소스(정렬) */
const jvmDirFiles = (tree) => memo(tree, "jvm-dirfiles", () => {
  const by = new Map();
  for (const f of [...tree.files.keys()].filter(isJvmSrc).sort()) {
    const d = dirOf(f);
    if (!by.has(d)) by.set(d, []);
    by.get(d).push(f);
  }
  return by;
});

/** 이 파일이 찾아볼 소스 루트 — package 선언으로 거꾸로 구한 자기 루트 → 같은 모듈의 src/main/* → 레포의 나머지 src/main/* */
function jvmRoots(tree, rel, pkg) {
  const all = memo(tree, "jvm-roots", () => [...tree.dirs].filter((d) => JVM_SRC_ROOT.test(d)).sort());
  const own = [];
  const pkgDir = pkg.split(".").join("/");
  const d = dirOf(rel);
  if (pkg && (d === pkgDir || d.endsWith(`/${pkgDir}`))) own.push(d.slice(0, d.length - pkgDir.length).replace(/\/$/, ""));
  const mod = (r) => r.replace(JVM_SRC_ROOT, "");
  const mine = all.filter((r) => rel.startsWith(mod(r) ? `${mod(r)}/` : ""));
  return [...new Set([...own, ...mine, ...all])];
}

/** 파일 → 그 파일이 선언한 package(없으면 "") — 파일마다 한 번만 파싱 · 풀기(jvmClassFile)와 package 색인(jvmPkgIndex)이 같은 메모를 읽음(import 마다 대상 파일을 다시 훑던 자리 · 리뷰 R2-02) */
function jvmDeclPkg(tree, f) {
  const by = memo(tree, "jvm-declpkg", () => new Map());
  if (!by.has(f)) by.set(f, jvmImportsOf(tree.text(f) || "").pkg);
  return by.get(f);
}

/**
 * 점 경로 앞부분 k 단계가 소스 파일(클래스 파일 · 중첩 클래스·static 멤버는 앞 파일) → 그 파일 · 없으면 null
 * 그 파일이 다른 package 를 선언했으면 아님(package ≠ 폴더 · 4-3 리뷰 C-01 같은 뿌리)
 */
function jvmClassFile(tree, roots, segs) {
  for (let k = segs.length; k >= 2; k--) {
    const p = segs.slice(0, k).join("/");
    const want = segs.slice(0, k - 1).join(".");
    for (const r of roots) for (const e of JVM_EXT) {
      const f = join(r, p + e);
      if (!tree.has(f)) continue;
      const decl = jvmDeclPkg(tree, f);
      if (!decl || decl === want) return f;
    }
  }
  return null;
}

/** 선언한 package → 그 package 를 선언한 소스(정렬) — package ≠ 폴더 파일용(Kotlin 허용 · HireLog 32개) · 처음 쓸 때 한 번 다 읽음 */
const jvmPkgIndex = (tree) => memo(tree, "jvm-pkgs", () => {
  const files = [...tree.files.keys()].filter(isJvmSrc).sort();
  tree.prefetch(files);
  const by = new Map();
  for (const f of files) {
    const p = jvmDeclPkg(tree, f);
    if (!p) continue;
    if (!by.has(p)) by.set(p, []);
    by.get(p).push(f);
  }
  return by;
});

/** package 선언이 없는 소스 — 폴더로만 package 를 정함 */
const jvmNoPkgFiles = (tree) => memo(tree, "jvm-nopkg", () => {
  const declared = new Set([...jvmPkgIndex(tree).values()].flat());
  return new Set([...tree.files.keys()].filter((f) => isJvmSrc(f) && !declared.has(f)));
});

/** 트리가 아는 package — 선언한 package + package 선언 없는 소스의 폴더 package(소스 루트 기준) */
const jvmKnownPkgs = (tree) => memo(tree, "jvm-known", () => {
  const known = new Set(jvmPkgIndex(tree).keys());
  const roots = [...tree.dirs].filter((d) => JVM_SRC_ROOT.test(d)).sort((a, b) => b.length - a.length);
  for (const f of jvmNoPkgFiles(tree)) {
    const d = dirOf(f), r = roots.find((x) => d.startsWith(`${x}/`));
    if (r) known.add(d.slice(r.length + 1).split("/").join("."));
  }
  return known;
});

/**
 * JVM import 점 이름 → { pkg: 조각[], cls: 클래스 조각 | null } — package 판정 한 자리(풀기 · staged 대조 키 · 4-3 재리뷰 R2-01·R2-03)
 * 와일드카드 = 이름 전체가 아는 package 면 그 package · 그 밖은 아는 package 뒤가 대문자 조각(클래스 멤버 와일드카드)일 때만(4-3 재리뷰 R3-01 ·
 *   트리에 없는 하위 package 의 와일드카드 com.acme.svc.generated.* 를 부모로 풀던 꼴) ·
 * 명시 이름 = 아는 package 중 이름보다 짧은 가장 긴 앞부분(그 뒤가 끝 하나이거나 대문자 조각일 때만 — 앞부분만 같은 외부 이름 com.acme.external.Lib 은 아님) ·
 * 모르면 글자 모양: 첫 대문자 조각(클래스) 앞까지(트리에 없는 생성 클래스 QueryDSL Q·kapt 포함) · 대문자가 없으면 와일드카드는 전부 · 그 밖은 끝 하나(최상위 함수·속성)를 뺀 것
 * cls = package 바로 뒤 조각(없으면 null = 와일드카드 · package 이름 그 자체)
 */
function jvmSplit(known, segs, wildcard) {
  if (wildcard && known.has(segs.join("."))) return { pkg: segs, cls: null };
  for (let k = segs.length - 1; k >= 1; k--) {
    if (!known.has(segs.slice(0, k).join("."))) continue;
    if (/^[A-Z]/.test(segs[k]) || (!wildcard && k === segs.length - 1)) return { pkg: segs.slice(0, k), cls: segs[k] };
    break;
  }
  const c = segs.findIndex((s, i) => i > 0 && /^[A-Z]/.test(s));
  const pkg = c > 0 ? segs.slice(0, c) : wildcard ? segs : segs.slice(0, -1);
  return { pkg, cls: pkg.length < segs.length ? segs[pkg.length] : null };
}

/**
 * Java·Kotlin import 하나 → { file } | { pkg, files }(패키지로만 찾음 · files = 그 package 의 소스 전부) | { ext } | { undecided }
 * 순서 = 경로 클래스 파일(선언 package 가 맞을 때) → 그 package 를 선언한 파일 중 클래스 이름 파일 →
 *   package 묶음 = 그 package 를 선언한 파일 + 경로 폴더의 package 선언 없는 파일(4-3 리뷰 C-01 · 폴더만 보면 package ≠ 폴더 파일이 빠지거나 섞임)
 */
function resolveJvm(tree, rel, pkg, imp) {
  const segs = imp.name.split(".");
  const roots = jvmRoots(tree, rel, pkg);
  const file = jvmClassFile(tree, roots, segs);
  if (file) return { file };
  const pkgSegs = jvmSplit(jvmKnownPkgs(tree), segs, imp.wildcard).pkg;
  const pkgName = pkgSegs.join(".");
  const idx = jvmPkgIndex(tree);
  const declared = idx.get(pkgName) || [];
  const exact = declared.find((f) => stem(f) === segs[pkgSegs.length]);
  if (exact) return { file: exact };
  const dirs = jvmDirFiles(tree), noPkg = jvmNoPkgFiles(tree);
  const inDirs = roots.flatMap((r) => dirs.get(join(r, pkgSegs.join("/"))) || []).filter((f) => noPkg.has(f));
  const all = [...new Set([...declared, ...inDirs])];
  if (all.length) return { pkg: pkgName, files: all.filter((f) => f !== rel) };
  const head = segs.slice(0, 2);
  const internal = roots.some((r) => tree.dirs.has(join(r, head.join("/")))) || [...idx.keys()].some((p) => p === head.join(".") || p.startsWith(`${head.join(".")}.`));
  return internal ? { undecided: imp.name } : { ext: imp.name };
}

/** JVM import 의 대조 키 이름 — 와일드카드는 끝에 `.*`(staged 대조가 명시 이름과 가름 · 4-3 재리뷰 R3-01) · 미판정 보고 spec 과 pkgs[].name 은 `.*` 없이 */
const jvmNameKey = (imp) => (imp.wildcard ? `${imp.name}.*` : imp.name);

// ── 파일 분석 ───────────────────────────────────────────────────────────

/**
 * 파일 하나 → { edges: [{ to, typeOnly, line, endLine, name? }], exts: [{ name, line, endLine }], pkgs: [{ name, pkg, files, line, endLine }], undecided }
 * edges.name = JVM import 이름(대조 키 · staged.judgeFile) · dedupe 는 간선(순환·진입점 그래프 · 층 판정)만 — 이름은 names 에 모두 남김
 * 패키지로만 찾은 JVM 대상(클래스 이름 ≠ 파일 이름) = 간선 없음 · 선언 루트 안팎 없이 pkgs 에 실음 — 층 판정과 미판정 보고는 staged.factsOf 가
 *   import 하나마다(패키지 파일 전부의 판정이 같을 때만 · 재리뷰 4a R2-01 처방) · 루트 밖이면 판정할 층이 없어 판정도 보고도 없음
 */
function analyze(tree, decl, rel, text) {
  const edges = [], exts = [], undecided = [], pkgs = [];
  const lang = langOf(rel);
  const push = (r, imp, spec) => {
    const at = { line: imp.line, endLine: imp.endLine, startLine: imp.startLine || imp.line };
    const key = lang === "jvm" ? { key: jvmNameKey(imp) } : {};
    if (r.pkg) pkgs.push({ name: spec, pkg: r.pkg, files: r.files, ...at, ...key });
    else if (r.file && r.file !== rel) edges.push({ to: r.file, typeOnly: !!imp.typeOnly, ...at, ...(lang === "jvm" ? { name: key.key } : {}) });
    else if (r.ext) exts.push({ name: r.ext, ...at, ...key });
    else if (r.undecided) undecided.push({ file: rel, line: imp.line, spec: r.undecided || spec, ...key, why: "대상 파일을 못 찾음" });
  };
  if (lang === "python") for (const imp of pyImports(text)) for (const r of resolvePy(tree, decl, rel, imp)) push(r, imp);
  if (lang === "typescript") {
    const p = tsImports(text);
    for (const imp of p.imports) push(resolveTs(tree, rel, imp.spec), imp, imp.spec);
    for (const u of p.undecided) undecided.push({ file: rel, ...u });
  }
  if (lang === "jvm") {
    const p = jvmImportsOf(text);
    for (const imp of p.imports) push(resolveJvm(tree, rel, p.pkg, imp), imp, imp.name);
  }
  return { edges: dedupeEdges(edges), exts, pkgs, undecided };
}

/** 같은 대상은 한 간선 — 실행 의존이 타입 전용을 이김 · 합친 간선의 JVM import 이름은 names 에 모두(대조 키 · 4a R2-12) */
function dedupeEdges(edges) {
  const by = new Map();
  const names = new Map();
  const sites = new Map(); // 같은 대상 import 의 모든 줄 — 예외 주석은 줄마다 봄(리뷰 S-12 · staged.allowAt)
  for (const e of edges) {
    const prev = by.get(e.to);
    if (!prev || (prev.typeOnly && !e.typeOnly)) by.set(e.to, e);
    if (e.name) names.set(e.to, [...(names.get(e.to) || []), e.name]);
    sites.set(e.to, [...(sites.get(e.to) || []), { line: e.line, startLine: e.startLine, endLine: e.endLine, typeOnly: !!e.typeOnly }]);
  }
  return [...by.values()].map((e) => ({ ...e, ...(names.has(e.to) ? { names: names.get(e.to) } : {}), ...(sites.get(e.to).length > 1 ? { sites: sites.get(e.to) } : {}) }));
}

/** 가장 가까운 package.json 에 서버 프레임워크 의존 · package.json 없으면 false */
function tsServerDeps(rel, read) {
  for (let d = path.posix.dirname(rel); ; d = path.posix.dirname(d)) {
    const dir = d === "." ? "" : d;
    const text = read(join(dir, "package.json"));
    if (text !== null && text !== undefined) { const j = readJsonc(text) || {}; const deps = { ...j.dependencies, ...j.devDependencies, ...j.peerDependencies }; return TS_BACKEND_DEPS.some((n) => n in deps); }
    if (dir === "") return false;
  }
}

/**
 * 빌드 글 두 벌(같은 위치) — code = 주석만 지움(문자열은 둠 — 플러그인 id 가 문자열) · bare = 문자열까지 비움(구조 찾기용)
 * 문자열 속 `/*`·`//`·`{`·`plugins {` 를 구조로 읽지 않음(4-3 리뷰 C-06 · glob `'**\/*.kt'` 가 주석 시작으로 읽혀 뒤 Android 표지가 지워지던 말없는 통과)
 */
function buildViews(text) {
  const t = String(text);
  let code = "", bare = "", i = 0;
  const keep = (end) => { code += t.slice(i, end); bare += blank(t.slice(i, end)); i = end; };
  const drop = (end) => { const sp = blank(t.slice(i, end)); code += sp; bare += sp; i = end; };
  while (i < t.length) {
    if (t.startsWith("//", i)) { const e = t.indexOf("\n", i); drop(e < 0 ? t.length : e); continue; }
    if (t.startsWith("/*", i)) { const e = t.indexOf("*/", i + 2); drop(e < 0 ? t.length : e + 2); continue; }
    const tq = t.startsWith('"""', i) ? '"""' : t.startsWith("'''", i) ? "'''" : null;
    if (tq) { const e = t.indexOf(tq, i + 3); keep(e < 0 ? t.length : e + 3); continue; }
    if (t[i] === '"' || t[i] === "'") { keep(stringEnd(t, i, t[i])); continue; }
    code += t[i]; bare += t[i]; i++;
  }
  return { code, bare };
}

/** 맨 앞 칸 `plugins {` 블록 안쪽 글들(중괄호 짝은 bare 로 셈 · 글은 code 에서) */
function pluginBlocks(v) {
  const out = [];
  for (const m of v.bare.matchAll(/^plugins\s*\{/gm)) {
    let depth = 1, i = m.index + m[0].length;
    const from = i;
    for (; i < v.bare.length && depth; i++) depth += v.bare[i] === "{" ? 1 : v.bare[i] === "}" ? -1 : 0;
    out.push(v.code.slice(from, i - 1));
  }
  return out;
}

/** plugins 블록 → 항목(줄·`;` 로 가름 · `.` 으로 시작하는 줄은 앞 항목에 이어 붙임 — alias(…)\n  .apply(false) · 4a R5-04 S9) */
function pluginItems(block) {
  const items = [];
  for (const raw of block.split("\n")) {
    const line = raw.trim();
    if (line.startsWith(".") && items.length) items[items.length - 1] += line;
    else items.push(...line.split(";").map((x) => x.trim()));
  }
  return items.filter(Boolean);
}

/**
 * 이 빌드 파일이 Android 플러그인을 적용하나 — 적용 자리만: plugins 항목(id · 버전 카탈로그 alias) · 맨 앞 칸 `apply plugin` · 맨 앞 칸 `android {`
 * 항목마다 `apply false` 면 안 씀(한 줄 plugins 섞임 · 4a Q4-02) · 모듈 목록·project 참조·주석·문자열 속 이름은 안 셈(4a R5-04)
 */
function jvmAndroidApplied(text) {
  const v = buildViews(text);
  const applied = pluginBlocks(v).flatMap(pluginItems).filter((it) => !JVM_APPLY_FALSE.test(it));
  if (applied.some((it) => JVM_ANDROID_ID.test(it) || JVM_ANDROID_ALIAS.test(it))) return true;
  for (const m of v.bare.matchAll(/^apply\s*\(?\s*plugin\s*[:=]/gm)) if (JVM_ANDROID_PLUGIN_STR.test(v.code.slice(m.index + m[0].length))) return true;
  return /^android\s*\{/m.test(v.bare);
}

/**
 * 선언 안 한 JVM 파일이 서버 백엔드인가 — 서버 표지 = 조상 빌드 파일 어디든(멀티 모듈의 라이브러리 모듈도 루트가 Spring 이면 백엔드 ·
 *   `apply false` 줄도 셈 — Spring 멀티 모듈 표준 꼴 4a R3-13) · Android 표지 = 모듈 자신의 빌드 파일(가장 가까운 조상)에서만 적용 자리로(4a R5-04 ·
 *   루트·부모 pom 의 글이 서버 모듈을 빼던 말없는 통과)
 */
function jvmServerBuild(rel, read) {
  let server = false, own = true;
  for (let d = path.posix.dirname(rel); ; d = path.posix.dirname(d)) {
    const dir = d === "." ? "" : d;
    const texts = JVM_BUILD_FILES.map((n) => read(join(dir, n))).filter(Boolean);
    if (texts.length && own && texts.some(jvmAndroidApplied)) return false;
    if (texts.length) own = false;
    if (texts.some((text) => JVM_BACKEND_MARKS.some((m) => text.includes(m)))) server = true;
    if (dir === "") return server;
  }
}

/**
 * 백엔드 파일인가(판정 한 벌 — 커밋 판정 isBackend 와 편집 지목 arch-pointer 가 함께 씀 · 후속 P-07)
 * Python 전부 · TS·Java·Kotlin 은 선언 루트 안이거나 서버 프레임워크(TS = 가까운 package.json · JVM = 조상 빌드 파일)
 * @param {(rel:string)=>string|null} read 레포 기준 파일 읽기(없으면 null) @param {(key:string, fn:()=>boolean)=>boolean} [cached]
 */
function isBackendBy(rel, decl, read, cached = (_key, fn) => fn()) {
  const lang = langOf(rel);
  if (lang === "python") return true;
  if (lang !== "typescript" && lang !== "jvm") return false;
  if (D.rootOf(rel, decl)) return true;
  const key = `be:${lang}:${path.posix.dirname(rel)}`;
  return cached(key, () => (lang === "typescript" ? tsServerDeps(rel, read) : jvmServerBuild(rel, read)));
}

/** 백엔드 파일인가 — git 트리 위의 isBackendBy */
const isBackend = (tree, decl, rel) => isBackendBy(rel, decl, (p) => (tree.has(p) ? tree.text(p) : null), (k, fn) => memo(tree, k, fn));

/** 진입점인가 — 파일 이름(main·server…) 또는 앱 객체(FastAPI()·NestFactory.create · @SpringBootApplication·main 함수) */
function isEntry(tree, rel) {
  return memo(tree, `entry:${rel}`, () => {
    const lang = langOf(rel);
    if (lang === "python") return PY_ENTRY_NAMES.has(stem(rel)) || PY_APP_OBJECT.test(tree.text(rel) || "");
    if (lang === "typescript") return TS_ENTRY_NAMES.has(stem(rel)) || TS_APP_OBJECT.test(tree.text(rel) || "");
    if (lang === "jvm") return JVM_ENTRY.test(blankJvm(tree.text(rel) || ""));
    return false;
  });
}

/** 판정 대상 소스인가 */
const isSource = (rel) => langOf(rel) !== null && !isTest(rel) && !/^\.devkit\//.test(rel);

module.exports = {
  blankPy, blankJs, blankJvm, pyImports, tsImports, jvmImports, lineIndex,
  git, GitReadError, catBatch, treeFiles, stagedChanges, rangeChanges, makeTree,
  dirOf, resolvePy, resolveTs, resolveJvm, jvmPackageOf: (text) => jvmImportsOf(text).pkg, jvmPkgIndex, jvmKnownPkgs, jvmSplit, jvmNameKey, tsConfigFor, analyze, isBackend, isBackendBy, isEntry, isSource, isTest, langOf, JVM_EXT, ALLOW, MAX_GRAPH_FILES, TS_BACKEND_DEPS, readJsonc,
};
