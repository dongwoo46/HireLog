"use strict";
/**
 * JVM 기준선 만들기(`run.cjs --create-baseline <프로젝트 폴더>` · feature format-static-checks 5단계 J7 · 사람 결정 2026-11-15 «기준선 생성 + 경로 경고»).
 *
 * 왜: 기준선 없는 Kotlin 프로젝트는 켜는 순간 거의 모든 커밋이 막힘(paper-trading collector-api 165파일 중 158 · 2026-11-15 실측) —
 *   레포마다 손으로 안내하지 않고 devkit 명령 하나로 «기존 위반은 기준선 · 새 위반만 막기»를 켬.
 * 자리: <폴더>/config/ktlint/baseline.xml(Gradle ktlint 플러그인과 같은 꼴 · 경로는 그 폴더 기준) · <폴더>/config/detekt/baseline.xml —
 *   판정(J6 nearestDir)이 읽는 바로 그 자리 · 이미 있으면 덮지 않음(사람이 지우고 다시).
 * 대상: git 이 아는 <폴더> 아래 .kt·.kts(작업트리 내용) 중 자기 기준선을 가진 더 깊은 하위 프로젝트 파일은 뺌(그 프로젝트 몫).
 * 설정·임시 사본·도구는 판정과 같음(mirror · prepare · detektConfig) — 만든 기준선과 판정이 갈리지 않게.
 * PMD 는 기준선 기능이 없어 만들지 않음(.java 는 바뀐 파일 전체 판정 · 설계 10.3).
 */
const fs = require("fs");
const path = require("path");
const { spawnSync } = require("child_process");
const J = require("./jvm.cjs");
const S = require("./jvm-static.cjs");

const DETEKT_BASELINE = "config/detekt/baseline.xml";
const isKotlin = (rel) => /\.kts?$/.test(rel);

/** "." · "svc/" → "" · "svc" · 레포 밖·없는 폴더면 null. */
function projectDir(root, arg) {
  const abs = path.resolve(root, arg);
  const rel = path.relative(root, abs).split(path.sep).join("/");
  if (rel.startsWith("..") || path.isAbsolute(rel)) return null;
  try { return fs.statSync(abs).isDirectory() ? rel : null; } catch { return null; }
}

/** git 이 아는(추적·스테이징) 파일 중 dir 아래 · 작업트리에 있는 것. */
function knownFiles(root, dir) {
  const r = spawnSync("git", ["-c", "core.quotePath=false", "ls-files", "-z", "--", dir || "."], { cwd: root, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });
  if (r.status !== 0) throw new Error(`git ls-files 실패(${J.firstLine(r.stderr) || `exit ${r.status}`})`);
  return r.stdout.split("\0").filter(Boolean).filter((rel) => { try { return fs.statSync(path.join(root, rel)).isFile(); } catch { return false; } });
}

/** near 가 dir 보다 깊은 하위 프로젝트인가 — 그 파일은 그 프로젝트 기준선 몫. */
const deeper = (near, dir) => near !== null && near !== dir && (dir === "" || near.startsWith(`${dir}/`));

function writeNew(root, rel, text) {
  const abs = path.join(root, rel);
  fs.mkdirSync(path.dirname(abs), { recursive: true });
  fs.writeFileSync(abs, text, { flag: "wx" }); // 사이에 누가 만들었으면 덮지 않고 실패
}

/** ktlint 기준선 — 그 폴더 사본을 cwd 로 baseline 보고(경로 = 폴더 기준 상대). @returns {{count:number}|{error:string}} */
function ktlintBaseline(root, dir, rels) {
  const p = J.prepare("ktlint");
  if (p.missing) return { error: `${p.missing} 없음` };
  const m = J.mirror(root, rels.map((rel) => ({ rel, text: fs.readFileSync(path.join(root, rel), "utf8"), tree: "real" })));
  try {
    const cwd = path.join(m.base, "real", ...dir.split("/").filter(Boolean));
    const out = path.join(m.base, "ktlint-baseline.xml");
    const r = J.runTool(p.cmd, [`--reporter=baseline,output=${out}`, ...rels.map((rel) => path.relative(cwd, m.at("real", rel)))], cwd);
    const failed = J.spawnFailure(r) || (r.status !== 0 && r.status !== 1 ? `exit ${r.status} · ${J.firstLine(r.stderr || r.stdout)}` : null);
    if (failed) return { error: `ktlint 실행 실패(${failed})` };
    let text;
    try { text = fs.readFileSync(out, "utf8"); } catch { return { error: `ktlint 기준선 출력 없음(exit ${r.status} · ${J.firstLine(r.stdout || r.stderr)})` }; }
    if (!/<baseline\b/.test(text)) return { error: "ktlint 기준선 출력이 baseline XML 이 아님" };
    writeNew(root, path.posix.join(dir, J.KT_BASELINE), text);
    return { count: (text.match(/<error\b/g) || []).length };
  } finally {
    fs.rmSync(m.base, { recursive: true, force: true });
  }
}

/** detekt 기준선 — 판정과 같은 설정(devkit 기본 + 그 폴더 detekt.yml). */
function detektBaseline(root, dir, rels) {
  const p = J.prepare("detekt");
  if (p.missing) return { error: `${p.missing} 없음` };
  const cfg = S.detektConfig(root, dir);
  if (!cfg) return { error: "detekt 기본 설정 없음(.devkit/lint/detekt/devkit.yml)" };
  const m = J.mirror(root, rels.map((rel) => ({ rel, text: fs.readFileSync(path.join(root, rel), "utf8"), tree: "real" })));
  try {
    const out = path.join(m.base, "detekt-baseline.xml");
    const r = J.runTool(p.cmd, ["--input", rels.map((rel) => m.at("real", rel)).join(","), "--config", cfg.configs.join(","), "--build-upon-default-config",
      "--create-baseline", "--baseline", out], m.base);
    const failed = J.spawnFailure(r) || (r.status !== 0 && r.status !== 2 ? `exit ${r.status} · ${J.firstLine(r.stderr || r.stdout)}` : null);
    if (failed) return { error: `detekt 실행 실패(${failed})` };
    let text;
    try { text = fs.readFileSync(out, "utf8"); } catch { return { error: `detekt 기준선 출력 없음(exit ${r.status})` }; }
    if (!/<SmellBaseline\b/.test(text)) return { error: "detekt 기준선 출력이 SmellBaseline XML 이 아님" };
    writeNew(root, path.posix.join(dir, DETEKT_BASELINE), text);
    return { count: (text.match(/<ID>/g) || []).length };
  } finally {
    fs.rmSync(m.base, { recursive: true, force: true });
  }
}

const TOOLS = [
  { name: "ktlint", file: () => J.KT_BASELINE, near: (root, rel) => J.nearestDir(root, rel, J.KT_BASELINE), make: ktlintBaseline },
  { name: "detekt", file: () => DETEKT_BASELINE, near: (root, rel) => S.detektDir(root, rel), make: detektBaseline },
];

/**
 * @param {string} root 레포 루트 @param {string} arg 프로젝트 폴더(레포 기준 · "." = 루트)
 * @returns {{code:number, lines:string[]}}
 */
function createBaseline(root, arg) {
  const dir = projectDir(root, arg);
  if (dir === null) return { code: 1, lines: [`✖ devkit baseline — ${path.relative(root, path.resolve(root, arg)) || arg}: 레포 안 폴더가 아님`] };
  const all = knownFiles(root, dir);
  const kt = all.filter(isKotlin);
  if (!kt.length) return { code: 1, lines: [`✖ devkit baseline — ${dir || "."}: git 이 아는 .kt·.kts 없음`] };
  const lines = [], errors = [];
  for (const t of TOOLS) {
    const target = path.posix.join(dir, t.file());
    if (fs.existsSync(path.join(root, target))) { lines.push(`  - ${target} 이미 있음 — 그대로 둠(다시 만들려면 지우고 다시 실행)`); continue; }
    const rels = kt.filter((rel) => !deeper(t.near(root, rel), dir));
    const r = t.make(root, dir, rels);
    if (r.error) errors.push(`  - ${t.name}: ${r.error}`);
    else lines.push(`  - ${target} 만듦(파일 ${rels.length}개 · 기존 위반 ${r.count}건)`);
  }
  if (all.some((rel) => rel.endsWith(".java"))) lines.push("  - .java: PMD 는 기준선 기능이 없어 만들지 않음 — 바뀐 파일 전체를 판정");
  const head = errors.length ? `✖ devkit baseline — ${dir || "."}: 실패 ${errors.length}건` : `✓ devkit baseline — ${dir || "."}`;
  return { code: errors.length ? 1 : 0, lines: [head, ...lines, ...errors, ...(errors.length ? [] : ["  ↳ 만든 기준선은 «기록(기준선)» 별도 커밋으로 — 그 뒤 새 위반만 막힘"])] };
}

module.exports = { createBaseline, projectDir, DETEKT_BASELINE };
