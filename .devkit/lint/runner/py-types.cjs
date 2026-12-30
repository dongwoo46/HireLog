"use strict";
/**
 * 파이썬 타입 검사(kind types · feature lint-auto-install 2단계 · 제안 lint-arch-auto-install-and-py-types 수용 5~8) — 바뀐 .py 를 pyrefly 로 검사.
 *
 * 왜: 파이썬은 컴파일러가 인자 수·타입을 안 봐서 ruff·semgrep 만으론 «인자 빠진 호출»이 운영 500 까지 감(2026-11-27 done_cancels 사고 ·
 *   ruff ALL 0건). Kotlin 의 컴파일 오류 몫을 타입 검사기가 맡음. 도구 = pyrefly(사람 결정 2026-11-30 · 정식 1.0 · 기준선 내장 · 문서상 실험 기능) ·
 *   mypy·pyright 를 선언한 레포도 pyrefly 가 기본(사람 결정 2026-12-01 «mypy 는 다른 레포에서 안 씀»).
 * 실측(pyrefly 1.5.1 · 2026-12-01) — 아래가 이 모듈의 모양을 정함:
 *   1. 설정 파일(pyrefly.toml · pyproject [tool.pyrefly])이 없으면 basic 프리셋이라 인자 누락이 조용히 0건 → 설정이 없을 때만 `--preset default` 를 줌.
 *   2. 파일을 직접 줘도 `--force-exclude` 면 제외 파일을 말없이 건너뜀(0 errors 로 «통과» 처럼 보임) → 결과 stderr 의 «N modules» 가 준 파일 수와
 *      같을 때만 «실제로 검사됨»(다르면 파일 하나씩 다시 물음 · 파일이 많거나 줄을 못 읽으면 증명 안 함).
 *   3. 기준선 파일은 `--update-baseline` 로 만들지만(오류 하나당 한 항목), 판정에 `--baseline` 을 쓰지 않음 — pyrefly 는 «경로·종류·설명이 같은 오류»를 개수와
 *      상관없이 전부 숨겨, 기준선에 하나 있는 파일에 같은 오류를 더 넣어도 통과함(실측: 기록 1개 · 오류 3개 → 0건 표시). 그래서 기준선을 직접 읽어
 *      같은 (경로·종류·설명) 항목을 개수만큼만 빼고(앞선 줄부터) 남는 것을 새 오류로 막음.
 *   4. JSON 의 severity 가 error 가 아닌 진단(info·warn)은 pyrefly 도 «0 errors» 로 셈 · 기준선도 error 만 적음 → error 만 막음.
 * 프로젝트 = 파일에서 가장 가까운 조상 폴더 중 config/pyrefly/baseline.json · pyrefly.toml · pyproject.toml 이 있는 곳(없으면 레포 루트) — pyrefly 는 그 폴더에서 돎.
 * 커밋 훅(스테이징 내용 판정)은 작업트리가 스테이징과 다른 .py·설정이 있으면 스테이징 트리의 필요한 파일만 임시 폴더에 풀어(`git checkout-index`) 거기서 돎 —
 *   타입 검사는 import 한 다른 파일도 읽어서, 파일 하나만 같은지 보면 일부만 스테이징했을 때 거짓 통과·거짓 차단(리뷰 C-01·Q-02).
 * 증명(ran)에 안 넣는 경우: 끄는 주석(`pyrefly: ignore` · `type: ignore`)이 든 파일 · 제외 설정으로 건너뛴 파일 · 실행 실패.
 * 못 찾으면 커밋 훅·CI 에서 missing(실패 아님): 안 깐 레포는 «pyrefly»(CI 도 «검사 안 함» 표시 — 린트 설치 PR 이 깔기 전에 CI 가 깨지지 않게) ·
 *   기준선·설정이 이미 있는 레포는 «pyrefly(기준선·설정 있음)» — CI 는 설치가 빠진 것을 실패로 드러냄 · 편집 직후는 말 없음.
 */
const fs = require("fs");
const os = require("os");
const path = require("path");
const { spawnSync } = require("child_process");

const BASELINE = "config/pyrefly/baseline.json";
const PROJECT_MARKERS = [BASELINE, "pyrefly.toml", "pyproject.toml"];
const SUPPRESS = /#\s*(?:pyrefly|type):\s*ignore\b/;
const MAX_ONE_BY_ONE = 8; // 모듈 수가 안 맞을 때 파일마다 다시 돌리는 상한(한 번 2.6~5.6초 실측 · 넘으면 증명 안 함)
const MISSING_ENABLED = "pyrefly(기준선·설정 있음)";
const exists = (p) => { try { return fs.statSync(p).isFile(); } catch { return false; } };
const firstLine = (t) => String(t || "").split("\n").map((l) => l.trim()).find(Boolean) || "";

/** 폴더(레포 기준 · "" = 루트)에 가장 가까운 pyrefly 프로젝트 폴더. */
function projectDirOf(root, rel) {
  for (let d = path.posix.dirname(rel); ; d = path.posix.dirname(d)) {
    const dir = d === "." ? "" : d;
    if (PROJECT_MARKERS.some((m) => exists(path.join(root, dir, m)))) return dir;
    if (dir === "") return "";
  }
}

/** 레포가 pyrefly 설정을 직접 가졌나 — 있으면 프리셋을 덮지 않음. */
function hasOwnConfig(root, dir) {
  if (exists(path.join(root, dir, "pyrefly.toml"))) return true;
  try { return /^\s*\[tool\.pyrefly\b/m.test(fs.readFileSync(path.join(root, dir, "pyproject.toml"), "utf8")); } catch { return false; }
}

const baselineFile = (root, dir) => path.join(root, dir, BASELINE);

/** stderr 의 «N modules» → 숫자("1,234 modules" 도) · 없으면 null. */
function parseModules(stderr) {
  const m = /\b([\d,]+) modules?\b/.exec(String(stderr));
  return m ? Number(m[1].replace(/,/g, "")) : null;
}

const VENVS = [".venv", "venv"];
const ENV_MAKERS = [["uv.lock", "uv sync"], ["poetry.lock", "poetry install"]];

/** 링크된 작업트리면 메인 체크아웃 — 아니면(메인·CI·서브모듈) null. */
function mainCheckoutOf(root) {
  try { if (!fs.statSync(path.join(root, ".git")).isFile()) return null; } catch { return null; }
  const r = spawnSync("git", ["rev-parse", "--path-format=absolute", "--git-common-dir"], { cwd: root, encoding: "utf8" });
  return r.status === 0 && path.basename(r.stdout.trim()) === ".git" ? path.dirname(r.stdout.trim()) : null;
}

const real = (p) => { try { return fs.realpathSync(p); } catch { return path.resolve(p); } };

/** 프로젝트 폴더 → 레포 루트("")까지의 조상 목록. */
function ancestorsOf(dir) {
  const chain = [dir];
  while (chain[chain.length - 1]) { const up = path.posix.dirname(chain[chain.length - 1]); chain.push(up === "." ? "" : up); }
  return chain;
}

/** 폴더 top 의 d 에 있는 가상환경 경로 — 없으면 undefined. */
const venvIn = (top, d) => VENVS.map((v) => path.join(top, d, v)).find((p) => fs.existsSync(p));

/**
 * VIRTUAL_ENV 가 같은 레포의 다른 체크아웃 것인지(#3949 — 메인에서 연 세션이 작업트리에서 커밋). 작업트리에서만 참.
 * 가장 깊은 체크아웃이 임자(작업트리가 메인 폴더 아래 있어서). 마지막 조각은 안 풂 — 가상환경이 레포 밖 링크여도 임자는 놓인 자리.
 */
function inheritedVenv(root) {
  const value = process.env.VIRTUAL_ENV;
  if (!value || !mainCheckoutOf(root)) return false;
  const r = spawnSync("git", ["worktree", "list", "--porcelain"], { cwd: root, encoding: "utf8" });
  if (r.status !== 0) return false;
  const at = path.join(real(path.dirname(value)), path.basename(value));
  const owner = r.stdout.split("\n").filter((l) => l.startsWith("worktree ")).map((l) => real(l.slice("worktree ".length)))
    .filter((top) => at.startsWith(top + path.sep)).sort((a, b) => b.length - a.length)[0];
  return !!owner && owner !== real(root);
}

/** 검사기에 줄 환경 — 물려받은 값이면 작업트리 것으로 바꿈. PATH 는 앞에 붙이기만(실행 파일을 PATH 로 찾은 경우). */
function toolEnv(root, dir, inherited) {
  if (!inherited) return process.env;
  const env = { ...process.env };
  const own = ancestorsOf(dir).map((d) => venvIn(root, d)).find(Boolean);
  if (!own) { delete env.VIRTUAL_ENV; return env; }
  env.VIRTUAL_ENV = own;
  env.PATH = [path.join(own, "bin"), env.PATH].filter(Boolean).join(path.delimiter);
  return env;
}

/**
 * 메인엔 있는 가상환경이 이 작업트리에 없으면 안내 한 줄 — 그대로 돌리면 메인의 옛 코드를 읽어 «없는 속성» 가짜 오류 수십 건(#3912 F1 재현).
 * VIRTUAL_ENV 를 켠 셸은 사람이 고른 환경이라 판정 안 함 — 같은 레포의 다른 체크아웃 값은 예외(#3949). @returns {string|null}
 */
function missingEnv(root, dir, inherited) {
  const main = process.env.VIRTUAL_ENV && !inherited ? null : mainCheckoutOf(root);
  if (!main) return null;
  const chain = ancestorsOf(dir);
  if (chain.some((d) => venvIn(root, d))) return null;
  // 물려받은 값이면 메인에 같은 자리가 없어도 안내 — 조용히 돌면 검사기가 조상 폴더의 남의 환경을 고름(리뷰 C-01 실측)
  const at = chain.find((d) => venvIn(main, d)) ?? (inherited ? dir : undefined);
  if (at === undefined) return null;
  const maker = ENV_MAKERS.find(([lock]) => exists(path.join(root, at, lock)));
  return `파이썬 환경 없음 — 이 작업트리에 가상환경이 없어 타입을 재지 못함. 만들기: ${maker ? `\`${maker[1]}\`` : "가상환경 설치"}${at ? ` (실행 폴더 ${at})` : ""}`;
}

/** 환경이 없는 프로젝트 — 파일마다 같은 이유를 싣고 `env` 표지로 한 줄만 찍게 함. */
function markNoEnv(group, entries, message) {
  for (const f of group) Object.assign(entries[f.rel], { passed: false, error: message, env: true });
}

/** pyrefly 한 번 — cwd = 프로젝트 폴더 · files 앞에 `--`(대시로 시작하는 파일명이 옵션으로 읽히지 않게) · error 등급만. */
function run(bin, cwd, extra, files, env) {
  const r = spawnSync(bin, ["check", "--output-format", "json", "--summary=full", ...extra, ...(files.length ? ["--", ...files] : [])], { cwd, env, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
  if (r.error) return { error: `실행 실패(${r.error.code || r.error.message})` };
  if (r.signal) return { error: `중단됨(${r.signal})` };
  if (r.status !== 0 && r.status !== 1) return { error: `exit ${r.status} · ${firstLine(r.stderr || r.stdout)}` };
  // 준 파일이 전부 --force-exclude 로 제외되면 종료 0 에 두 출력이 모두 빔(실측 pyrefly 1.5.3 · 제안 lint-pyrefly-empty-output-excluded-2026-12-17) — «읽을 수 없음» 이 아니라 «대상 0건»
  if (r.status === 0 && !String(r.stdout).trim() && !String(r.stderr).trim()) return { errors: [], modules: 0 };
  let parsed = null;
  try { parsed = JSON.parse(r.stdout); } catch { parsed = null; }
  if (!parsed || !Array.isArray(parsed.errors)) return { error: `exit ${r.status} · 결과를 못 읽음 · ${firstLine(r.stderr || r.stdout)}` };
  if (r.status === 1 && !parsed.errors.length) return { error: "exit 1 인데 오류 목록이 비어 있음" };
  return { errors: parsed.errors.filter((x) => x.severity === undefined || x.severity === "error"), modules: parseModules(r.stderr) };
}

/** 프리셋 인자 — 설정이 없으면 default 프리셋. */
const presetArgs = (root, dir) => (hasOwnConfig(root, dir) ? [] : ["--preset", "default"]);

const keyOf = (x) => [x.path, x.name, x.concise_description || x.description || ""].join("\u0000");

/** 기준선 파일 → 항목 수 Map(경로·종류·설명) · 없으면 null · 못 읽으면 { error }. */
function readBaseline(root, dir) {
  const file = baselineFile(root, dir);
  if (!exists(file)) return null;
  try {
    const budget = new Map();
    for (const x of JSON.parse(fs.readFileSync(file, "utf8")).errors) budget.set(keyOf(x), (budget.get(keyOf(x)) || 0) + 1);
    return budget;
  } catch { return { error: `${BASELINE} 를 못 읽음(JSON 아님 · errors 목록 없음) — 지우고 --create-baseline 으로 다시` }; }
}

/** 기준선에 있는 만큼(앞선 줄부터)을 빼고 남은 새 오류만 — budget 은 호출마다 새로 복사해 씀. */
function newErrors(errors, budget) {
  const left = new Map(budget || []);
  return [...errors].sort((a, b) => String(a.path).localeCompare(String(b.path)) || (a.line || 0) - (b.line || 0)).filter((x) => {
    const n = left.get(keyOf(x)) || 0;
    if (n > 0) { left.set(keyOf(x), n - 1); return false; }
    return true;
  });
}

/** files 중 pyrefly 가 실제로 검사한 파일 — 모듈 수가 같으면 전부 · 다르면 하나씩(상한 안에서) · 그 밖은 없음. */
function checkedSet(bin, cwd, args, rels, first, env) {
  if (first.modules === 0) return new Set(); // 전부 제외 — 파일마다 다시 불러도 같은 빈 출력(제안 판정 수정 1)
  if (first.modules === rels.length) return new Set(rels);
  if (first.modules === null || rels.length > MAX_ONE_BY_ONE) return new Set();
  const out = new Set();
  for (const rel of rels) {
    const one = run(bin, cwd, [...args, "--force-exclude"], [rel], env);
    if (!one.error && one.modules === 1) out.add(rel);
  }
  return out;
}

/** 오류 경로(프로젝트 폴더 기준)를 레포 기준으로. */
const repoRel = (dir, p) => path.posix.normalize(path.posix.join(dir, String(p).split(path.sep).join("/")));

function judgeProject({ base, bin, proof, env }, dir, group, entries) {
  const args = presetArgs(base, dir);
  const budget = readBaseline(base, dir);
  if (budget && budget.error) { for (const f of group) { entries[f.rel].passed = false; entries[f.rel].error = budget.error; } return; }
  const baseline = !!budget;
  const cwd = path.join(base, dir);
  const rels = group.map((f) => path.posix.relative(dir || ".", f.rel));
  const res = run(bin, cwd, [...args, "--force-exclude"], rels, env);
  const byRel = new Map();
  if (!res.error) for (const x of newErrors(res.errors, budget)) { const k = repoRel(dir, x.path); byRel.set(k, [...(byRel.get(k) || []), x]); }
  const checked = res.error || !proof ? new Set() : new Set([...checkedSet(bin, cwd, args, rels, res, env)].map((r) => repoRel(dir, r)));
  for (const f of group) {
    const e = entries[f.rel];
    if (res.error) { e.passed = false; e.error = `pyrefly ${res.error}`; continue; }
    const errs = byRel.get(f.rel) || [];
    if (errs.length) {
      e.passed = false;
      for (const x of errs) e.violations.push({ tool: "types", rule: `pyrefly:${x.name}`, line: x.line || null, endLine: x.stop_line || undefined, message: x.concise_description || x.description || "" });
      continue;
    }
    if (proof && checked.has(f.rel) && !SUPPRESS.test(f.text)) e.ran.push({ kind: "types", rule: "pyrefly", baseline });
  }
}

/**
 * 작업트리 ≠ 스테이징인 .py·설정·기준선 판별(있으면 스테이징 트리에서 판정).
 * 이름바꿈·복사 항목(-z 출력의 X·Y 가 R·C)은 옛 경로 조각이 하나 더 붙으므로 건너뜀(R2-02).
 * 스테이징 안 된 새 파일(??)도 «다름»: 복사본엔 안 들어가 가져다 쓰면 CI 와 같게 막힘(R3-02).
 * 설정은 하위 프로젝트 것까지: pathspec 의 `*` 가 슬래시를 넘음(R2-03).
 */
function worktreeDiffers(root) {
  const r = spawnSync("git", ["status", "--porcelain=v1", "-z", "--untracked-files=all", "--", "*.py", "*.pyi", "*pyrefly.toml", "*pyproject.toml", "*baseline.json"], { cwd: root, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
  if (r.status !== 0) return true; // 못 가리면 안전한 쪽(스테이징 트리에서)
  const parts = r.stdout.split("\0");
  for (let i = 0; i < parts.length; i += 1) {
    const l = parts[i];
    if (l.length <= 3) continue;
    if (l[1] !== " " || l.startsWith("??")) return true;
    if (l[0] === "R" || l[0] === "C") i += 1; // 옛 경로 조각
  }
  return false;
}

const STALE_MS = 3600 * 1000;

/** 이전 실행이 신호로 끊겨 남긴 복사본 정리 — 신호 처리기는 쓰지 않음(동기 실행 중 시간초과 종료를 막음 · R3-01). */
function sweepStaleMirrors() {
  let names = [];
  try { names = fs.readdirSync(os.tmpdir()).filter((n) => n.startsWith("devkit-pytypes-")); } catch { return; }
  for (const n of names) {
    const dir = path.join(os.tmpdir(), n);
    try { if (Date.now() - fs.statSync(dir).mtimeMs > STALE_MS) fs.rmSync(dir, { recursive: true, force: true }); } catch { /* 다른 실행이 지우는 중 */ }
  }
}

/**
 * 스테이징 트리 중 판정에 필요한 것(.py·.pyi·pyrefly·pyproject 설정·기준선)만 임시 폴더에 품 +
 * 파일이 속한 폴더와 그 조상의 가상환경 폴더(.venv·venv)를 이어 줌(.gitignore 라 안 풀려 서드파티 import 가 가짜 오류로 막힘 · R2-01·R3).
 * @param {string[]} rels 판정 대상 파일(레포 기준) @returns {string} 폴더
 */
function stagedMirror(root, rels) {
  sweepStaleMirrors();
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "devkit-pytypes-"));
  const ls = spawnSync("git", ["ls-files", "-z", "--", "*.py", "*.pyi", "*pyrefly.toml", "*pyproject.toml", "*baseline.json"], { cwd: root, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
  const co = ls.status === 0 ? spawnSync("git", ["checkout-index", "-f", "-z", "--stdin", `--prefix=${dir}/`], { cwd: root, input: ls.stdout, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 }) : ls;
  if (co.status !== 0) { fs.rmSync(dir, { recursive: true, force: true }); throw new Error(`스테이징 트리를 못 풂(git exit ${co.status} · ${firstLine(co.stderr)})`); }
  const dirs = new Set([""]);
  for (const rel of rels) for (let d = path.posix.dirname(rel); d !== "."; d = path.posix.dirname(d)) dirs.add(d);
  for (const d of dirs) for (const v of [".venv", "venv"]) {
    try {
      if (!fs.statSync(path.join(root, d, v)).isDirectory()) continue;
      fs.mkdirSync(path.join(dir, d), { recursive: true });
      fs.symlinkSync(path.join(root, d, v), path.join(dir, d, v));
    } catch { /* 가상환경 폴더가 없으면 이을 것 없음 */ }
  }
  return dir;
}

/** 안 깐 레포인지 — 기준선·설정이 이미 있으면 «켠 레포»(CI 가 설치 빠짐을 실패로 드러냄). */
const enabledRepo = (root, files) => files.some((f) => { const d = projectDirOf(root, f.rel); return exists(baselineFile(root, d)) || hasOwnConfig(root, d); });

/**
 * 판정 — files 는 python 만 · 결과는 entries 에(run.cjs judgeFiles 가 부름).
 * @param {string} bin pyrefly 실행 파일(없으면 null → missing)
 * @param {{proof:boolean, report:boolean, staged:boolean}} mode proof = 증거 기록 · report = missing 알림(편집 직후는 false) · staged = 스테이징 내용 판정(커밋 훅)
 */
function typesPy(root, files, entries, mode, bin) {
  if (!files.length) return;
  if (!bin) { if (mode.report) for (const f of files) entries[f.rel].missing.push(enabledRepo(root, files) ? MISSING_ENABLED : "pyrefly"); return; }
  const inherited = inheritedVenv(root);
  const mirror = mode.staged && worktreeDiffers(root) ? stagedMirror(root, files.map((f) => f.rel)) : null;
  const base = mirror || root;
  try {
    const groups = new Map();
    for (const f of files) { const d = projectDirOf(base, f.rel); groups.set(d, [...(groups.get(d) || []), f]); }
    for (const [dir, group] of groups) {
      const missing = missingEnv(root, dir, inherited); // 임시 복사본이 아니라 원래 작업트리를 봄
      if (missing) markNoEnv(group, entries, missing);
      else judgeProject({ base, bin, proof: mode.proof, env: toolEnv(root, dir, inherited) }, dir, group, entries);
    }
  } finally {
    if (mirror) fs.rmSync(mirror, { recursive: true, force: true });
  }
}

/**
 * `run.cjs --create-baseline <폴더>` 의 파이썬 몫 — 프로젝트마다 지금 오류를 config/pyrefly/baseline.json 에 한 번 만듦(있으면 안 덮음).
 * 프로젝트 = 판정과 같은 규칙(파일에서 가장 가까운 pyproject.toml·pyrefly.toml·기준선 폴더) + 사람이 준 폴더 자신 — 하위 프로젝트 오류는 그 프로젝트 기준선 몫이라
 * 상위 기준선에 넣지 않음(판정은 가장 가까운 프로젝트 기준선만 읽어 어긋남 · 리뷰 C-03·Q-04).
 * @param {string} dir 사람이 준 폴더(레포 기준 · "" = 루트) @param {string[]} knownPy git 이 아는 .py(레포 기준)
 * @returns {{lines:string[], errors:string[]}}
 */
function createPyBaseline(root, dir, knownPy, bin) {
  const deeper = (a, b) => (a.length >= b.length ? a : b);
  const projOf = (rel) => deeper(projectDirOf(root, rel), dir);
  const dirs = [...new Set(knownPy.map(projOf))].sort();
  const lines = [], errors = [];
  const inherited = inheritedVenv(root);
  for (const d of dirs) {
    const target = path.posix.join(d, BASELINE);
    if (exists(path.join(root, target))) { lines.push(`  - ${target} 이미 있음 — 그대로 둠(다시 만들려면 지우고 다시 실행)`); continue; }
    if (!bin) { errors.push(`  - pyrefly: 없음(${target})`); continue; }
    const missing = missingEnv(root, d, inherited); // 남의 환경으로 만든 기준선은 가짜 오류를 굳혀 진짜 오류를 가림(리뷰 C-02)
    if (missing) { errors.push(`  - pyrefly: ${missing}(${target})`); continue; }
    const made = writeBaseline({ root, bin, env: toolEnv(root, d, inherited) }, d, (p) => projOf(repoRel(d, p)) === d);
    if (made.error) errors.push(`  - pyrefly: ${made.error}`);
    else lines.push(`  - ${target} 만듦(기존 오류 ${made.count}건 · pyrefly 기준선은 문서상 실험 기능)`);
  }
  return { lines, errors };
}

/** 폴더 d 에서 pyrefly 기준선을 임시 파일로 만들어 owns(경로)인 오류만 골라 기준선 자리에 씀. */
function writeBaseline({ root, bin, env }, d, owns) {
  const tmp = path.join(fs.mkdtempSync(path.join(os.tmpdir(), "devkit-pybase-")), "baseline.json");
  try {
    const r = spawnSync(bin, ["check", "--summary=none", ...presetArgs(root, d), "--baseline", tmp, "--update-baseline"], { cwd: path.join(root, d), env, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
    if (r.error || (r.status !== 0 && r.status !== 1)) return { error: `실행 실패(${r.error ? r.error.code || r.error.message : `exit ${r.status} · ${firstLine(r.stderr || r.stdout)}`})` };
    let errors;
    try { errors = JSON.parse(fs.readFileSync(tmp, "utf8")).errors; } catch { return { error: "기준선 출력을 못 읽음" }; }
    const mine = errors.filter((x) => owns(x.path));
    const out = baselineFile(root, d);
    fs.mkdirSync(path.dirname(out), { recursive: true });
    fs.writeFileSync(out, `${JSON.stringify({ errors: mine }, null, 2)}\n`, { flag: "wx" }); // 사이에 누가 만들었으면 덮지 않고 실패
    return { count: mine.length };
  } finally {
    fs.rmSync(path.dirname(tmp), { recursive: true, force: true });
  }
}

module.exports = { typesPy, createPyBaseline, projectDirOf, hasOwnConfig, parseModules, BASELINE, MISSING_ENABLED };
