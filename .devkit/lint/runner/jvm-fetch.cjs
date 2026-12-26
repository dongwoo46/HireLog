#!/usr/bin/env node
"use strict";
/**
 * devkit jvm-fetch — JVM 린터(ktlint·detekt·google-java-format·PMD)를 판·sha256 고정으로 캐시에 받기.
 *
 * 자리: lint/runner(lint-sync 가 소비 레포 .devkit/lint/runner/ 로 복사) — 소비 레포 CI 엔 devkit tools/ 가 없어
 *   lint-gate 템플릿이 사본의 이것을 부름(설계 10.2 J4) · devkit 쪽 입구 tools/lint-jvm-fetch.js 는 이것을 그대로 부름.
 *   CI 는 사본을 base 커밋 것으로 덮은 뒤 부르므로 판 표·sha256 도 base 것(PR 이 표를 고쳐 다른 jar 를 받게 못 함).
 *
 * 왜: 로컬·CI 가 같은 판이어야 같은 파일이 같게 판정됨(사람 결정 2026-11-15 · 설계 10.1 «도구 설치»).
 *   brew·Gradle 플러그인은 판이 레포·기계마다 갈리고 Gradle 기동은 수십 초.
 * 판 표: lint/runner/jvm-tools.json(SSoT · lint-sync 가 실행기 옆에 복사) · 캐시: ~/.devkit/cache/jvm-lint/<도구>-<판>/
 * 실행기(J2·J3)는 launch() 로만 도구를 찾음 — PATH 의 다른 판은 안 씀 · 네트워크로 받지 않음(커밋 훅 = «증명 없음»).
 * 받기는 임시 폴더에 끝까지 받고 크기·sha256 대조 뒤 표식을 쓰고 이름 바꾸기 — 끊긴 받기·바뀐 판은 표식 불일치로 «없음».
 *
 * 사용: node <이 파일> [--lang kotlin,java] [--check] [--mirror <주소>] [--json] | --plan
 *   --check = 네트워크 없이 캐시만 봄 · --mirror = <주소>/<파일 이름> 에서 받음(체크섬은 그대로 대조)
 *   --plan = 지금 git 레포가 추적하는 .kt·.kts·.java 로 «langs=<언어들>»·«java=<하한>» 두 줄(GITHUB_OUTPUT 꼴 · JVM 파일 없으면 빈 값)
 *   exit 0 = 도구 전부 있음·Java 판 충분 · 1 = 없음·받기 실패·Java 부족(--plan 은 git 못 읽음) · 2 = 사용법
 */
const fs = require("fs");
const path = require("path");
const { spawnSync } = require("child_process");
const { download, sha256Of } = require("./https-download.cjs");

const J = require("./jvm-tools.cjs"); // 판 표·캐시 자리·launch 는 실행기 사본과 한 자리(사본은 tools/ 를 못 부름)
const { specs, specOf, cacheRoot, toolDir, installed, launch, DONE_MARK } = J;
const LANGS = ["kotlin", "java"];

/** 언어 → 도구 이름들 · 모르는 언어는 예외. @param {string[]} langs */
function toolsFor(langs, s = specs()) {
  const bad = langs.filter((l) => !LANGS.includes(l));
  if (bad.length) throw new Error(`모르는 언어: ${bad.join(", ")} (가능: ${LANGS.join(", ")})`);
  return Object.keys(s).filter((n) => langs.includes(s[n].lang));
}

/** 그 언어들의 도구가 요구하는 Java 하한(가장 높은 javaMin). */
function javaMinFor(langs, s = specs()) {
  return Math.max(...toolsFor(langs, s).map((n) => s[n].javaMin));
}

const fileName = (spec) => decodeURIComponent(path.posix.basename(new URL(spec.url).pathname));

/** zip 풀기 — JDK 의 jar 도구(실행에 JDK 가 이미 필요 · GNU tar 는 zip 을 못 풂). */
function unzip(cwd, file) {
  const r = spawnSync("jar", ["--extract", "--file", file], { cwd, encoding: "utf8" });
  if (r.status !== 0) throw new Error(`압축 풀기 실패(${r.error ? r.error.message : (r.stderr || "").trim() || `exit ${r.status}`}) — JDK 의 jar 도구가 필요`);
}

/** 임시 폴더를 제자리로 — 남이 먼저 끝냈으면 그것을 씀 · 표식 없는 옛 폴더(끊긴 받기)는 치움. */
function place(tmp, name, o) {
  const dir = toolDir(name, specOf(name, o), o);
  if (installed(name, o)) return;
  fs.rmSync(dir, { recursive: true, force: true });
  try { fs.renameSync(tmp, dir); } catch (e) { if (!installed(name, o)) throw e; }
}

/** 받기(I/O · 멱등). @param {string} name @param {{specs?:object, mirror?:string, home?:string}} [o] */
async function fetchTool(name, o = {}) {
  const spec = specOf(name, o);
  if (installed(name, o)) return { status: "present", dir: toolDir(name, spec, o) };
  fs.mkdirSync(cacheRoot(o), { recursive: true });
  const tmp = fs.mkdtempSync(path.join(cacheRoot(o), `.tmp-${name}-${spec.version}-`));
  try {
    const file = path.join(tmp, fileName(spec));
    const src = o.mirror ? `${o.mirror.replace(/\/+$/, "")}/${encodeURIComponent(fileName(spec))}` : spec.url;
    await download(src, file, { agent: "devkit-lint-jvm-fetch" });
    const size = fs.statSync(file).size;
    if (size !== spec.size) throw new Error(`${name} 크기 불일치(받은 ${size}바이트 · 판 표 ${spec.size}바이트) — 잘린 파일이거나 릴리즈가 바뀜`);
    const got = await sha256Of(file);
    if (got !== spec.sha256) throw new Error(`${name} sha256 불일치(받은 ${got} · 판 표 ${spec.sha256}) — 받은 파일을 쓰지 않음`);
    if (spec.unpack === "zip") { unzip(tmp, file); fs.rmSync(file); } else if (spec.unpack) throw new Error(`모르는 unpack: ${spec.unpack}`);
    fs.writeFileSync(path.join(tmp, DONE_MARK), `${spec.sha256}\n`);
    place(tmp, name, o);
    return { status: "fetched", dir: toolDir(name, spec, o) };
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
}

const { parseJavaMajor, javaMajor } = J;

const EXT_LANG = { ".kt": "kotlin", ".kts": "kotlin", ".java": "java" };

/** 파일 이름들 → 언어(LANGS 순서) · 하한. 순수. @param {string[]} files @returns {{langs:string[], java:number|null}} */
function planOf(files, s = specs()) {
  const seen = new Set(files.map((f) => EXT_LANG[path.extname(f).toLowerCase()]).filter(Boolean));
  const langs = LANGS.filter((l) => seen.has(l));
  return { langs, java: langs.length ? javaMinFor(langs, s) : null };
}

/** cwd 의 git 추적 파일 — 못 읽으면 예외(빈 목록으로 이어가지 않음 = JVM 검사가 조용히 빠지지 않게). */
function trackedFiles(cwd = process.cwd()) {
  const r = spawnSync("git", ["ls-files", "-z"], { cwd, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
  if (r.status !== 0) throw new Error(`git ls-files 실패(${r.error ? r.error.message : (r.stderr || "").trim() || `exit ${r.status}`})`);
  return r.stdout.split("\0").filter(Boolean);
}

function parseArgs(argv) {
  const o = { langs: LANGS, check: false, json: false, mirror: null, plan: false };
  if (argv.length === 1 && argv[0] === "--plan") return { ...o, plan: true };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--check") o.check = true;
    else if (a === "--json") o.json = true;
    else if ((a === "--lang" || a === "--mirror") && argv[i + 1] && !argv[i + 1].startsWith("--")) {
      if (a === "--lang") o.langs = argv[++i].split(",").map((x) => x.trim()).filter(Boolean);
      else o.mirror = argv[++i];
    } else return null;
  }
  return o;
}

/** 도구마다 확인 또는 받기 — 하나가 실패해도 나머지는 계속하고 실패를 모아 알림. */
async function runTools(names, o) {
  const out = [];
  for (const name of names) {
    const spec = specOf(name);
    if (o.check) { const got = installed(name); out.push({ name, version: spec.version, status: got ? "present" : "missing", dir: got ? got.dir : null }); continue; }
    try {
      if (!installed(name)) process.stderr.write(`lint-jvm-fetch: ${name} ${spec.version} 받는 중(${Math.round(spec.size / 1e6)}MB)\n`);
      const r = await fetchTool(name, { mirror: o.mirror });
      out.push({ name, version: spec.version, status: r.status, dir: r.dir });
    } catch (e) {
      out.push({ name, version: spec.version, status: "failed", dir: null, error: e.message });
    }
  }
  return out;
}

function report(res, java, o) {
  const fetchCmd = `node "${o.self || __filename}" --lang ${o.langs.join(",")}`;
  const lines = res.map((t) => `${t.status === "failed" || t.status === "missing" ? "✖" : "✓"} ${t.name} ${t.version} — ${t.dir || (t.error || "캐시에 없음")}`);
  const javaOk = java.found !== null && java.found >= java.need;
  lines.push(`${javaOk ? "✓" : "✖"} java ${java.found === null ? "없음" : java.found} — 필요 ${java.need} 이상(JDK · PATH 의 java)`);
  if (res.some((t) => t.status === "missing")) lines.push(`받기: ${fetchCmd}`);
  return { lines, ok: javaOk && res.every((t) => t.status === "present" || t.status === "fetched") };
}

async function main(argv, self = __filename) {
  const o = parseArgs(argv);
  if (!o) { console.error(`사용: node ${path.basename(self)} [--lang kotlin,java] [--check] [--mirror <주소>] [--json] | --plan`); return 2; }
  o.self = self;
  if (o.plan) {
    let p;
    try { p = planOf(trackedFiles()); } catch (e) { console.error(`✖ ${e.message} — JVM 언어를 못 고름`); return 1; }
    process.stdout.write(`langs=${p.langs.join(",")}\njava=${p.java === null ? "" : p.java}\n`);
    return 0;
  }
  let names;
  try { names = toolsFor(o.langs); } catch (e) { console.error(`✖ ${e.message}`); return 2; }
  const res = await runTools(names, o);
  const java = { found: javaMajor(), need: javaMinFor(o.langs) };
  const r = report(res, java, o);
  if (o.json) process.stdout.write(`${JSON.stringify({ ok: r.ok, java, tools: res }, null, 2)}\n`);
  else console.log(r.lines.join("\n"));
  return r.ok ? 0 : 1;
}

if (require.main === module) main(process.argv.slice(2)).then((c) => { process.exitCode = c; });

module.exports = { specs, toolsFor, javaMinFor, planOf, trackedFiles, toolDir, installed, launch, fetchTool, parseJavaMajor, javaMajor, cacheRoot, main };
