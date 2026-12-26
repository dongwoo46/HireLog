"use strict";
/**
 * JVM 정적 분석(kind static · feature format-static-checks 5단계 J3 · 설계 10.1) — .kt·.kts = detekt · .java = PMD.
 *
 * 설정: detekt = 기본 설정 + .devkit/lint/detekt/devkit.yml(+ 그 프로젝트 config/detekt/detekt.yml 이 있으면 그 뒤에 얹음 · 뒤가 이김) ·
 *   PMD = 그 프로젝트 config/pmd/ruleset.xml 이 있으면 그것, 없으면 .devkit/lint/pmd/ruleset.xml(quickstart) · 둘 다 없으면 missing(…-config).
 *   «그 프로젝트» = 파일에서 가장 가까운 조상 폴더 중 config/detekt(detekt.yml·baseline.xml)·config/pmd/ruleset.xml 이 있는 곳(레포 루트 포함 ·
 *   J6 사람 결정 2026-11-15 — Gradle 하위 프로젝트는 설정·기준선을 자기 config/ 에 둠) · 프로젝트마다 JVM 한 번 · 위 폴더 것과 섞지 않음.
 * 기존 지적: detekt 는 그 프로젝트 config/detekt/baseline.xml(--create-baseline 으로 한 번 만듦)에 있는 지적을 안 막음 · PMD 는 기준선 기능이 없어
 *   바뀐 파일 전체(설계 10.3 — 사람 결정 2026-11-15 «지금대로 막기»).
 * 증명: detekt 는 맞는 파일·건너뛴 파일(excludes · 문법 오류 — 실측 1.23.8 말없이 건너뜀)이 같아 보임 → 카나리 함수를 붙인 사본을
 *   같은 실행에 넣어 카나리가 지적될 때만 · @Suppress 있는 파일은 증명 없음.
 *   PMD 는 처리 오류를 따로 냄(exit 5) → 카나리 없음 · 규칙 묶음에 exclude-pattern 이 있거나 NOPMD·@SuppressWarnings("PMD…") 파일은 증명 없음.
 * 호출 단위·도구 찾기·임시 사본은 jvm.cjs 와 같음(도구마다 커밋당 JVM 한 번 · 판·sha256 고정 캐시만).
 */
const fs = require("fs");
const path = require("path");
const J = require("./jvm.cjs");

const DETEKT_CANARY = "fun __devkit_detekt_canary__() {}\n"; // 기본 설정의 FunctionNaming·EmptyFunctionBlock 이 지적
const XML_ENT = { amp: "&", quot: "\"", apos: "'", lt: "<", gt: ">" };
// 문자 참조는 10진(&#54620;)·16진(&#xd55c; — detekt 1.23.8 이 ASCII 밖 글자에 씀 · 리뷰 P-01) 둘 다 · 4바이트 글자는 fromCodePoint
const unxml = (t) => String(t).replace(/&(amp|quot|apos|lt|gt|#(\d+)|#[xX]([0-9a-fA-F]+));/g, (_, n, d, h) => (d || h ? String.fromCodePoint(parseInt(d || h, d ? 10 : 16)) : XML_ENT[n]));
const attrs = (t) => Object.fromEntries([...String(t).matchAll(/(\w+)="([^"]*)"/g)].map((m) => [m[1], unxml(m[2])]));
const exists = (p) => { try { return fs.statSync(p).isFile(); } catch { return false; } };

/** 도구와 설정 — 못 쓰면 그 파일들 missing 에 적고 null. */
function ready(name, cfgMissing, cfg, files, entries) {
  const p = J.prepare(name);
  const why = p.missing || (!cfg ? cfgMissing : null);
  if (why) { for (const f of files) entries[f.rel].missing.push(why); return null; }
  return p.cmd;
}

/** checkstyle XML → Map(절대경로 → [{line, message, rule}]) · 못 읽으면 null. */
function parseCheckstyle(text) {
  if (!/<checkstyle\b/.test(String(text))) return null;
  const out = new Map();
  for (const m of String(text).matchAll(/<file\s+name="([^"]*)"\s*>([\s\S]*?)<\/file>/g)) {
    const errs = [...m[2].matchAll(/<error\s+([^>]*?)\/>/g)].map((e) => attrs(e[1]));
    out.set(unxml(m[1]), errs.map((a) => ({ line: Number(a.line), message: a.message, rule: String(a.source || "").replace(/^detekt\./, "") })));
  }
  return out;
}

/** detekt 프로젝트 폴더 — 가장 가까운 config/detekt/{detekt.yml,baseline.xml} 이 있는 조상 · 없으면 루트(""). */
function detektDir(root, rel) {
  const near = ["config/detekt/detekt.yml", "config/detekt/baseline.xml"].map((sub) => J.nearestDir(root, rel, sub)).filter((d) => d !== null);
  return near.sort((a, b) => b.length - a.length)[0] ?? "";
}

function detektConfig(root, dir = "") {
  const devkit = path.join(root, ".devkit", "lint", "detekt", "devkit.yml");
  if (!exists(devkit)) return null;
  const repo = path.join(root, dir, "config", "detekt", "detekt.yml");
  const baseline = path.join(root, dir, "config", "detekt", "baseline.xml");
  return { configs: [devkit, ...(exists(repo) ? [repo] : [])], baseline: exists(baseline) ? baseline : null };
}

const detektSuppressed = (text) => /@(?:file:)?Suppress(?:Warnings)?\s*\(/.test(String(text));
const withDetektCanary = (text) => `${text}${!text || text.endsWith("\n") ? "" : "\n"}${DETEKT_CANARY}`;

/** detekt 한 번 — real·canary 사본 · @returns {{byPath: Map}|{error: string}} */
function detektRun(root, cmd, cfg, items) {
  const m = J.mirror(root, items);
  try {
    const out = path.join(m.base, "detekt-report.xml");
    const args = ["--input", items.map((i) => m.at(i.tree, i.rel)).join(","), "--config", cfg.configs.join(","), "--build-upon-default-config",
      ...(cfg.baseline ? ["--baseline", cfg.baseline] : []), "--report", `xml:${out}`];
    const r = J.runTool(cmd, args, m.base);
    const failed = J.spawnFailure(r);
    if (failed) return { error: failed };
    if (r.status !== 0 && r.status !== 2) return { error: `exit ${r.status} · ${J.firstLine(r.stderr) || J.firstLine(r.stdout)}` };
    let text = null;
    try { text = fs.readFileSync(out, "utf8"); } catch { text = null; }
    const parsed = text === null ? null : parseCheckstyle(text);
    if (!parsed || (r.status === 2 && !parsed.size)) return { error: `exit ${r.status} · 보고서 없음 · ${J.firstLine(r.stdout || r.stderr)}` };
    const byPath = J.matchReport(parsed, items.map((i) => m.at(i.tree, i.rel)));
    if (byPath.error) return byPath;
    return { byPath, at: m.at };
  } finally {
    fs.rmSync(m.base, { recursive: true, force: true });
  }
}

function judgeDetekt(root, files, entries, proof) {
  for (const [dir, group] of J.groupBy(files, (f) => detektDir(root, f.rel))) judgeDetektGroup(root, group, entries, proof, detektConfig(root, dir));
}

function judgeDetektGroup(root, files, entries, proof, cfg) {
  const cmd = files.length && ready("detekt", "detekt-config", cfg, files, entries);
  if (!cmd) return;
  const proving = proof ? files.filter((f) => !detektSuppressed(f.text)) : [];
  const items = [...files.map((f) => ({ rel: f.rel, text: f.text, tree: "real" })), ...proving.map((f) => ({ rel: f.rel, text: withDetektCanary(f.text), tree: "canary" }))];
  const res = detektRun(root, cmd, cfg, items);
  for (const f of files) {
    const e = entries[f.rel];
    if (res.error) { J.fail(e, `detekt 실행 실패(${res.error})`); continue; }
    const errs = res.byPath.get(res.at("real", f.rel)) || [];
    if (errs.length) {
      e.passed = false;
      for (const x of errs) e.violations.push({ tool: "static", rule: `detekt:${x.rule}`, line: x.line, message: x.message });
      continue;
    }
    const line = J.canaryLine(f.text);
    const hit = (res.byPath.get(res.at("canary", f.rel)) || []).some((x) => x.line >= line);
    if (proving.includes(f) && hit) e.ran.push({ kind: "static", rule: "detekt", baseline: !!cfg.baseline });
  }
}

const PMD_RULESET = "config/pmd/ruleset.xml";

function pmdRuleset(root, dir = null) {
  if (dir !== null) return { file: path.join(root, dir, PMD_RULESET), source: "repo" };
  const devkit = path.join(root, ".devkit", "lint", "pmd", "ruleset.xml");
  return exists(devkit) ? { file: devkit, source: "devkit" } : null;
}

const pmdSuppressed = (text) => /NOPMD/.test(String(text)) || /@SuppressWarnings\s*\([^)]*"PMD/.test(String(text));

/** PMD 한 번 — JSON 보고 · exit 0 = 없음 · 4 = 지적 · 5 = 처리 오류(파일별) · 그 밖 = 실행 실패. */
function pmdRun(root, cmd, ruleset, files) {
  const m = J.mirror(root, files.map((f) => ({ rel: f.rel, text: f.text, tree: "real" })));
  try {
    const out = path.join(m.base, "pmd-report.json");
    const list = path.join(m.base, "pmd-files.txt");
    fs.writeFileSync(list, files.map((f) => m.at("real", f.rel)).join("\n") + "\n");
    const r = J.runTool(cmd, ["check", "--no-cache", "--no-progress", "-R", ruleset.file, "-f", "json", "-r", out, "--file-list", list], m.base);
    const failed = J.spawnFailure(r);
    if (failed) return { error: failed };
    if (![0, 4, 5].includes(r.status)) return { error: `exit ${r.status} · ${J.firstLine(r.stderr) || J.firstLine(r.stdout)}` };
    let rep = null;
    try { rep = JSON.parse(fs.readFileSync(out, "utf8")); } catch { rep = null; }
    if (!rep || !Array.isArray(rep.files)) return { error: `exit ${r.status} · 보고서 없음` };
    if ((rep.configurationErrors || []).length) return { error: `설정 오류 · ${J.firstLine(JSON.stringify(rep.configurationErrors[0]))}` };
    const inputs = files.map((f) => m.at("real", f.rel));
    const viol = J.matchReport(rep.files.map((x) => [path.resolve(m.base, x.filename), x.violations || []]), inputs);
    if (viol.error) return viol;
    const perr = J.matchReport((rep.processingErrors || []).map((x) => [path.resolve(m.base, x.filename), x.message]), inputs);
    if (perr.error) return perr;
    return { viol, perr, at: (rel) => m.at("real", rel) };
  } finally {
    fs.rmSync(m.base, { recursive: true, force: true });
  }
}

function judgePmd(root, files, entries, proof) {
  for (const [dir, group] of J.groupBy(files, (f) => J.nearestDir(root, f.rel, PMD_RULESET))) judgePmdGroup(root, group, entries, proof, pmdRuleset(root, dir));
}

function judgePmdGroup(root, files, entries, proof, ruleset) {
  const cmd = files.length && ready("pmd", "pmd-config", ruleset, files, entries);
  if (!cmd) return;
  const excludes = /<exclude-pattern\b/.test(fs.readFileSync(ruleset.file, "utf8")); // 제외 대상을 파일별로 못 가림 → 증명 전부 보류
  const res = pmdRun(root, cmd, ruleset, files);
  for (const f of files) {
    const e = entries[f.rel];
    if (res.error) { J.fail(e, `pmd 실행 실패(${res.error})`); continue; }
    const perr = res.perr.get(res.at(f.rel));
    if (perr) { J.fail(e, `pmd 처리 오류: ${J.firstLine(perr)}`); continue; }
    const v = res.viol.get(res.at(f.rel)) || [];
    if (v.length) {
      e.passed = false;
      for (const x of v) e.violations.push({ tool: "static", rule: `pmd:${x.rule}`, line: x.beginline, message: x.description });
      continue;
    }
    if (proof && !excludes && !pmdSuppressed(f.text)) e.ran.push({ kind: "static", rule: "pmd", config: ruleset.source });
  }
}

/** 판정 — files 중 kotlin = detekt · java = PMD · 결과는 entries 에(run.cjs judgeFiles 가 부름). */
function staticJvm(root, files, entries, proof) {
  judgeDetekt(root, files.filter((f) => f.lang === "kotlin"), entries, proof);
  judgePmd(root, files.filter((f) => f.lang === "java"), entries, proof);
}

module.exports = { staticJvm, parseCheckstyle, detektDir, detektConfig, pmdRuleset, detektSuppressed, pmdSuppressed };
