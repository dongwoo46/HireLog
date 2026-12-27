#!/usr/bin/env node
// vendored from devkit v1.12.0 tools/check-component-standard.js
"use strict";
/**
 * check-component-standard — 만들기 규칙(rules/common/authoring/)을 부품마다 결정적으로 재는 CI 검사.
 *
 * 집행 조항: GA1 · GA3 · GA7 · GA8 · GA9 · GA10 · HK4 · HK5 · HK7 · AG2 · AG3 · CI1 · TL1 · TL4 · RU1
 * 근거: 설계 docs/design/component-creation-standard-2026-11.md 결정 5(등록부 하나) · 결정 6(CI 한 층 · 래칫)
 *
 * 판정 둘:
 *   빚(래칫) — 등록부 빈 칸 · 등록 안 된 git 훅·CI 단계(scripts.check · 워크플로 잡) · AG2·AG3·CI1·TL1·TL4·HK5 위반.
 *     기준선 파일과 대조해 새로 생기면 빨강, 기준선에 남았는데 고쳐졌으면 빨강(기준선 내리기 누락).
 *     기준선 올리기는 손으로만(ci-check 기준선 조항) — 도구는 첫 기준선 만들기와 내리기만 함.
 *   틀린 값(기준선 없음) — 채운 칸이 실제와 어긋남(조항 ID · tests/ 시험 제목 · hooks.json onFailure·timeout ·
 *     탈출구 명부) · HK7 위반 · RU1 위반. 지금 0건이라 처음부터 엄격.
 * 등록부: devkit = docs/eval/gate-liveness-ledger.json(훅은 roles · git 훅·CI 단계는 devices) ·
 *   소비 레포 = .claude/component-registry.json(devices · 틀 templates/ci/component-registry.template.json).
 * 소비 레포 장치(설계 PR 2a): .claude/settings.json 에 등록된 레포 훅(이름 = 명령 속 레포 안 스크립트의 레포 상대 경로 ·
 *   레포 밖 경로·인라인 명령은 «이름 없는 등록»으로 결과 글·JSON 에 밝힘) · .husky/·.githooks/ git 훅(_ 폴더·점 든 이름 제외) ·
 *   워크플로 잡 — 등록부에 없으면 «등록» 빚. git 레포면 추적 파일만(CI 체크아웃과 같게) · settings.local.json 은 개인 설정이라
 *   안 읽음 · settings.json 이 없으면 훅 등록 대조 안 함(결과 글·JSON 칸에 밝힘).
 *   소비 레포 조항 ID = 그 레포 원장·규칙 + 플러그인 공통 조항(devkit 원장·규칙 · CI 사본은 옆의 devkit-clause-ids.json).
 *   CI 단계 = templates/ci/component-standard.yml(엔진 사본은 base 커밋 것).
 * 쓰임 측정: CI 단계 결과(npm run check) — 측정 기록(O31)은 쓰지 않음.
 *
 * 사용: node tools/check-component-standard.js [--repo <dir>] [--json] [--lower-baseline | --init-baseline]
 *   --repo            소비 레포 모드(.claude/component-registry.json 과 같은 폴더의 기준선)
 *   --lower-baseline  고쳐진 빚을 기준선에서 지움(내리기만 · 새 빚이 있거나 기준선이 없으면 거부)
 *   --init-baseline   첫 기준선 만들기(기준선 파일이 이미 있으면 거부)
 * 종료 코드: 0 통과 · 1 판정 실패(새 빚 · 기준선 낡음 · 틀린 값) · 2 사용 오류(모르는 인자 · 없는 --repo 폴더 ·
 *   기준선 올리기 시도 · 기준선 없이 내리기 · 이미 있는 기준선에 init · init 때 git 없음·오류·얕은 클론이라 기준선 이력을 못 봄)
 */
const fs = require("fs");
const path = require("path");

const ROOT = path.join(__dirname, "..");
const DEVKIT_LEDGER = "docs/eval/gate-liveness-ledger.json";
const DEVKIT_BASELINE = "docs/eval/component-standard-baseline.json";
const CONSUMER_REGISTRY = ".claude/component-registry.json";
const CONSUMER_BASELINE = ".claude/component-standard-baseline.json";
const CONSUMER_SETTINGS = ".claude/settings.json";
const CONSUMER_GIT_HOOK_DIRS = [".husky", ".githooks"];
const PLUGIN_CLAUSES_FILE = "devkit-clause-ids.json"; // CI 사본 옆 공통 조항 목록 — CI 엔 devkit 원장이 없음
const DEVKIT_HOOK_RE = /hooks\/([\w-]+)\.js/;
const SCRIPT_EXT_RE = /\.(?:c?js|mjs|ts|sh|bash|py)$/; // 소비 레포 훅은 셸·파이썬도(실측 bico-app .claude/hooks/*.js)
const PROJECT_DIR_RE = /"?\$\{?CLAUDE_PROJECT_DIR\}?"?\//g;

const LIGHT_FIELDS = ["clause", "tests", "budgetMs", "record"];
const BLOCK_FIELDS = ["clause", "safetyFloor", "whyBlock", "permissionDeny", "layer", "overlaps", "tests", "message", "escape", "budgetMs", "onFailure", "record"];
const LAYERS = ["session", "commit", "push", "ci", "release"];
const STOP_EVENTS = ["Stop", "SubagentStop"];
const BLOCKING_TYPES = ["command", "http", "mcp_tool"];
const WRITE_TOOLS = ["Edit", "Write", "MultiEdit", "NotebookEdit"];

/** 역할 → 칸 갈래. 옛 이름 blocking 은 block 과 같음. */
function roleKind(role) {
  if (role === "blocking" || role === "block") return "block";
  if (role === "notice" || role === "inject" || role === "record") return "light";
  return null;
}

/** 갈래와 이벤트로 필수 칸. Stop 류 막는 장치만 stopRepeat(GA8). */
function requiredFields(kind, events) {
  if (kind !== "block") return [...LIGHT_FIELDS];
  const stop = [...(events || [])].some((e) => STOP_EVENTS.includes(e));
  return stop ? [...BLOCK_FIELDS, "stopRepeat"] : [...BLOCK_FIELDS];
}

/** 채운 칸인가 — 빈 글·빈 목록·빈 표는 빈 칸(빈 목록이 래칫·GA2 를 비켜 가던 길). */
function filled(v) {
  if (v === undefined || v === null || v === "") return false;
  if (Array.isArray(v)) return v.length > 0;
  if (typeof v === "object") return Object.keys(v).length > 0;
  return true;
}
const textOk = (v) => typeof v === "string" && v.trim().length > 0;
const asSet = (v) => (v instanceof Set ? v : new Set(v || []));

/** clause 칸 대조 — 원장 ID 이거나 none + 까닭(막는 장치는 none 불가 · GA2). */
function clauseProblems(entry, kind, ids) {
  const v = entry.clause;
  if (v === "none") {
    const out = [];
    if (!textOk(entry.clauseWhy)) out.push("clause none 인데 clauseWhy(까닭)가 비었습니다");
    if (kind === "block") out.push("막는 장치의 clause 가 none 입니다 — 조항이 없으면 알림만 허용(GA2)");
    return out;
  }
  const list = Array.isArray(v) ? v : [v];
  const bad = list.filter((id) => typeof id !== "string" || !ids.has(id));
  return bad.map((id) => `clause ${id} 가 조항 원장(ground-truth)·규칙 앵커에 없습니다`);
}

/** 시험 본문의 test·it·describe 제목들. */
function testTitles(body) {
  return [...String(body).matchAll(/\b(?:test|it|describe)(?:\.\w+)?\(\s*(["'`])((?:\\.|(?!\1)[^\\])*)\1/g)].map((m) => m[2]);
}

/** 시험 참조 하나 — «tests/파일» 또는 «tests/파일#제목 조각»(제목은 test·it·describe 제목 안에서만). */
function testRefProblem(ref, readText) {
  const [file, title] = String(ref).split("#");
  const segs = String(file).split("/");
  const inside = segs[0] === "tests" && segs.length > 1 && segs.every((s, i) => i === 0 || (s && s !== "." && s !== ".." && !/\s/.test(s)));
  const body = inside ? readText(file) : null;
  if (body === null) return `시험 ${file} 이 tests/ 에 없습니다`;
  if (title && !testTitles(body).some((t) => t.includes(title))) return `시험 ${file} 에 «${title}» 제목의 시험이 없습니다`;
  return null;
}

/** tests 칸 — 막는 장치는 {block, pass} 둘 다(GA5) · 나머지는 목록. */
function testsProblems(v, kind, readText) {
  const check = (refs) => refs.map((r) => testRefProblem(r, readText)).filter(Boolean);
  if (kind !== "block") return Array.isArray(v) ? check(v) : ["tests 는 시험 참조 목록입니다"];
  if (!v || typeof v !== "object" || Array.isArray(v)) return ["막는 장치의 tests 는 {block, pass} 꼴입니다"];
  const out = [];
  if (!Array.isArray(v.block) || !v.block.length) out.push("tests.block(맞는 차단 시험)이 비었습니다");
  if (!Array.isArray(v.pass) || !v.pass.length) out.push("tests.pass(오차단 시험)가 비었습니다");
  return out.concat(check([...(Array.isArray(v.block) ? v.block : []), ...(Array.isArray(v.pass) ? v.pass : [])]));
}

/** layer 칸 — 다섯 중 하나, 또는 레포 범위별 표. */
function layerProblems(v) {
  const vals = typeof v === "string" ? [v] : v && typeof v === "object" && !Array.isArray(v) ? Object.values(v) : null;
  if (!vals || !vals.length || vals.some((x) => !LAYERS.includes(x))) return [`layer 는 ${LAYERS.join("·")} 중 하나(또는 {devkit, consumer} 표)입니다`];
  return [];
}

/** 겹침 층(GA1 두 층 · GA10 한 층). */
function overlapProblems(entry) {
  if (entry.overlaps === undefined) return [];
  if (!Array.isArray(entry.overlaps)) return ["overlaps 는 목록입니다"];
  if (entry.safetyFloor === true && !entry.overlaps.length) return ["안전 바닥은 두 층입니다 — overlaps 가 비었습니다(GA1)"];
  if (entry.safetyFloor === false && entry.overlaps.length) { // 예외 = 사람이 겹침을 정한 장치(overlapsWhy 에 «사람 결정» 날짜와 근거 · GA10)
    return typeof entry.overlapsWhy === "string" && /사람 (결정|지시)/.test(entry.overlapsWhy) ? [] : ["안전 바닥이 아니면 한 층입니다 — overlaps 를 비우세요(GA10)"];
  }
  return [];
}

/** 고장 때 동작(GA1) — 훅은 hooks.json 등록과 대조 · 안전 바닥 git 훅은 failClosed 칸의 시험(소스 글자 추측은 꼴마다 새서 버림 · 재리뷰 3회차 N-02). */
function failureProblems(entry, ctx) {
  const out = [];
  if (filled(entry.safetyFloor) && typeof entry.safetyFloor !== "boolean") out.push("safetyFloor 는 true·false 입니다");
  if (filled(entry.onFailure) && !["block", "pass"].includes(entry.onFailure)) out.push("onFailure 는 block·pass 입니다");
  const reg = ctx.kind === "hook" ? ctx.reg : null;
  if (reg && entry.safetyFloor === true && reg.onFailure !== "block") out.push("안전 바닥인데 hooks.json 등록에 onFailure block 이 없습니다(GA1)");
  if (reg && filled(entry.onFailure) && entry.onFailure !== reg.onFailure) out.push(`onFailure ${entry.onFailure} 가 실제 등록(${reg.onFailure})과 다릅니다`);
  if (ctx.kind === "git" && entry.safetyFloor === true) {
    if (!filled(entry.failClosed)) out.push("안전 바닥 git 훅인데 failClosed 칸(판정 못 하면 막는다는 시험)이 비었습니다(GA1 예외)");
    else if (typeof entry.failClosed !== "string" || !/#\S/.test(entry.failClosed)) out.push("failClosed 는 «tests/<파일>#<제목 조각>» 문자열 하나입니다(제목 없이 파일만이면 아무 시험이나 통과)");
    else { const p = testRefProblem(entry.failClosed, ctx.readText); if (p) out.push(p); }
  }
  return out;
}

/** 대조할 등록이 없는 훅(Q-04) — 다른 훅이 띄우는 판정은 via 칸에 실제 등록 이름. */
function unregisteredHookProblems(entry, ctx) {
  if (ctx.kind !== "hook" || ctx.reg || ctx.regsKnown === false) return []; // 소비 레포는 등록을 아직 안 읽음 — 대조 안 함을 결과 글에 밝힘(재리뷰 N-01)
  const needs = entry.safetyFloor === true || filled(entry.onFailure) || filled(entry.budgetMs);
  return needs ? ["hooks.json 에 이 이름의 등록이 없어 onFailure·timeout·이벤트를 대조 못 합니다 — 띄우는 훅 이름을 via 칸에"] : [];
}

/** 시간 예산(HK4) — 양수이고 등록 timeout 안. */
function budgetProblems(v, reg) {
  if (!(typeof v === "number" && v > 0)) return ["budgetMs 는 양수 밀리초입니다"];
  if (reg && !reg.timeoutMs) return ["hooks.json 등록에 timeout 이 없어 budgetMs 를 대조 못 합니다(HK4)"];
  if (reg && v > reg.timeoutMs) return [`budgetMs ${v} 가 등록 timeout ${reg.timeoutMs}ms 를 넘습니다(HK4)`];
  return [];
}

/** 탈출구(GA7) — 표식 하나 · 명부에 있음 · 장치 코드가 기록 경로로 읽음. */
function escapeProblems(v, ctx) {
  if (v === "none") return [];
  if (typeof v !== "string") return ["escape 는 표식 하나(문자열)입니다 — 여럿이면 하나로 합치세요(GA7)"];
  const marker = /^devkit:[a-z][a-z0-9-]+$/.test(v);
  if (!marker && !(ctx.escapeMarkers || []).includes(v)) return [`escape ${v} 가 tools/escape-markers.js 명부에 없습니다`];
  const src = String(ctx.source || "");
  if (!src.includes(v)) return [`escape ${v} 를 장치 코드가 읽지 않습니다`];
  if (!marker && ctx.kind === "hook" && !/\b(escapeDeclared|recordEscapeUsed)\s*\(/.test(src)) return [`escape ${v} 를 기록 경로(escapeDeclared)로 읽지 않아 쓸 때 기록이 안 남습니다(GA7)`];
  return [];
}

/** stopRepeat(GA8) — stop_hook_active 라 적었으면 코드가 그 칸을 읽어야 함. */
function stopProblems(v, src) {
  if (!textOk(v)) return ["stopRepeat 는 연속 막음 처리 방식(stop_hook_active · 상태 장부)입니다"];
  if (v === "stop_hook_active" && !String(src || "").includes("stop_hook_active")) return ["stopRepeat stop_hook_active 인데 코드가 stop_hook_active 를 읽지 않습니다(GA8)"];
  return [];
}

/** 막는 장치만의 칸 대조. */
function blockProblems(entry, ctx, has) {
  const out = [];
  for (const f of ["whyBlock", "permissionDeny", "message"]) if (has(f) && !textOk(entry[f])) out.push(`${f} 는 비지 않은 글입니다`);
  if (has("layer")) out.push(...layerProblems(entry.layer));
  out.push(...overlapProblems(entry), ...failureProblems(entry, ctx));
  if (has("escape")) out.push(...escapeProblems(entry.escape, ctx));
  if (has("stopRepeat")) out.push(...stopProblems(entry.stopRepeat, ctx.source));
  return out;
}

/** 한 항목의 빈 칸과 틀린 값(GA9). 채운 칸만 대조. */
function entryProblems(name, entry, ctx) {
  const kind = roleKind(entry && entry.role);
  if (!kind) return { missing: ["role"], invalid: [] };
  // overlaps 만 빈 목록이 값(«겹침 없음» · GA10 이 요구하는 꼴)
  const has = (f) => (f === "overlaps" ? Array.isArray(entry.overlaps) || filled(entry.overlaps) : filled(entry[f]));
  const missing = requiredFields(kind, ctx.reg ? ctx.reg.events : []).filter((f) => !has(f));
  const invalid = [...unregisteredHookProblems(entry, ctx)];
  if (has("clause")) invalid.push(...clauseProblems(entry, kind, asSet(ctx.clauseIds)));
  if (has("tests")) invalid.push(...testsProblems(entry.tests, kind, ctx.readText));
  if (has("budgetMs")) invalid.push(...budgetProblems(entry.budgetMs, ctx.kind === "hook" ? ctx.reg : null));
  if (has("record") && !textOk(entry.record)) invalid.push("record 는 측정 기록 원장 이름입니다");
  if (kind === "block") invalid.push(...blockProblems(entry, ctx, has));
  return { missing, invalid: invalid.map((m) => `${name}: ${m}`) };
}

/** JSON 만으로 부르는 판정(원장 프로브용) — opts = { clauseIds[], texts{}, reg{events[],types[],timeoutMs,onFailure}, source, escapeMarkers[], kind }. */
function judgeEntryJson(name, entry, opts) {
  const o = opts || {};
  const reg = o.reg ? { ...o.reg, events: asSet(o.reg.events), types: asSet(o.reg.types) } : null;
  const texts = o.texts || {};
  return entryProblems(name, entry, {
    clauseIds: asSet(o.clauseIds), readText: (rel) => (rel in texts ? texts[rel] : null), reg,
    source: o.source || "", escapeMarkers: o.escapeMarkers || [], kind: o.kind || "hook", regsKnown: o.regsKnown !== false,
  });
}

/** 배선 파일들의 훅 등록 한 줄씩 — { event, h }. */
function registrationRows(configs) {
  const rows = [];
  for (const cfg of configs || []) {
    for (const [event, groups] of Object.entries((cfg && cfg.hooks) || {})) {
      for (const g of groups || []) rows.push(...((g && g.hooks) || []).map((h) => ({ event, h: h || {} })));
    }
  }
  return rows;
}

/** 명령 속 레포 안 스크립트 경로 — 토큰 하나가 통째로 상대 경로(확장자 있음 · 절대·~·.. 은 레포 밖) · 없으면 null. */
function repoScriptPath(command) {
  const toks = String(command || "").replace(PROJECT_DIR_RE, "").split(/[\s;|&()]+/).map((t) => t.replace(/^["']+|["']+$/g, ""));
  for (const t of toks) {
    if (!SCRIPT_EXT_RE.test(t) || /^[/~]/.test(t)) continue;
    const rel = t.replace(/^(?:\.\/)+/, "");
    const segs = rel.split("/");
    if (segs.every((s) => s && s !== "." && s !== ".." && /^[\w.@-]+$/.test(s))) return rel;
  }
  return null;
}

/** 등록 명령 → { name, file } · devkit 은 hooks/<이름>.js · 소비 레포는 레포 상대 경로가 곧 이름(확장자만 다른 두 훅이 합쳐지던 길 · 리뷰 C-05). */
function hookNameOf(command, consumer) {
  const s = String(command || "");
  if (!consumer) { const m = DEVKIT_HOOK_RE.exec(s); return m ? { name: m[1], file: null } : null; }
  const rel = repoScriptPath(s);
  return rel ? { name: rel, file: rel } : null;
}

/** 배선 파일들 → 이름별 { events, types, timeoutMs, onFailure, files } · 이름 없는 등록은 anonymous(소비 레포는 명령까지 unnamed) · consumer = 소비 레포 settings 꼴. */
function hookRegistrations(configs, opts) {
  const consumer = !!(opts && opts.consumer);
  const out = {};
  const anonymous = [];
  const unnamed = [];
  for (const { event, h } of registrationRows(configs)) {
    const hit = hookNameOf(h.command, consumer);
    if (!hit) { anonymous.push({ event, type: h.type || "command" }); unnamed.push({ event, command: String(h.command || h.prompt || "") }); continue; }
    const r = out[hit.name] || (out[hit.name] = { events: new Set(), types: new Set(), timeoutMs: null, onFailure: "pass", files: new Set() });
    if (hit.file) r.files.add(hit.file);
    r.events.add(event);
    r.types.add(h.type || "command");
    if (typeof h.timeout === "number") r.timeoutMs = Math.min(r.timeoutMs || Infinity, h.timeout * 1000);
    if (h.onFailure === "block") r.onFailure = "block";
  }
  Object.defineProperty(out, "anonymous", { value: anonymous, enumerable: false });
  Object.defineProperty(out, "unnamed", { value: unnamed, enumerable: false });
  return out;
}

/** HK7 — 막는 훅의 등록 형식이 command·http·mcp_tool 밖 · 이름 없는 prompt·agent 등록은 역할과 무관하게 위반. */
function hookTypeViolations(roles, regs) {
  const out = [];
  for (const [name, reg] of Object.entries(regs || {})) {
    if (roleKind(roles && roles[name] && roles[name].role) !== "block") continue;
    const bad = [...asSet(reg.types)].filter((t) => !BLOCKING_TYPES.includes(t));
    if (bad.length) out.push(`${name}: 막는 훅이 ${bad.join("·")} 형식입니다 — command·http·mcp_tool 로(HK7)`);
  }
  for (const a of (regs && regs.anonymous) || []) {
    if (!BLOCKING_TYPES.includes(a.type)) out.push(`${a.event} 의 ${a.type} 형식 훅: 다른 모델이 판정하는 훅입니다 — 막는 판정은 command·http·mcp_tool 로(HK7)`);
  }
  return out;
}

/** frontmatter 칸 하나 — 블록 스칼라·들여 쓴 목록·0열 목록까지 · CRLF 무시. */
function frontField(md, key) {
  const fm = /^---\n([\s\S]*?)\n---/.exec(String(md || "").replace(/\r\n/g, "\n"));
  if (!fm) return null;
  const lines = fm[1].split("\n");
  const at = lines.findIndex((l) => l.startsWith(`${key}:`));
  if (at < 0) return null;
  const tail = [];
  for (let i = at + 1; i < lines.length && /^(\s+\S|-\s)/.test(lines[i]); i++) tail.push(lines[i]);
  return [lines[at].slice(key.length + 1), ...tail].join("\n").trim();
}

/** tools 칸의 도구 이름 — 쉼표 한 줄 · [..] · YAML 목록 · 따옴표(주석 제외). */
function toolNames(v) {
  return String(v || "")
    .split("\n")
    .map((l) => l.replace(/#.*$/, ""))
    .join(",")
    .split(/[,\s[\]"'-]+/)
    .filter((t) => /^[A-Za-z_][\w]*$/.test(t));
}

/** AG2·AG3 — 읽기 전용 표시 에이전트의 쓰기 도구 · maxTurns 빠짐(빈 값 포함). */
function agentDebts(rel, md) {
  const out = {};
  const desc = frontField(md, "description") || "";
  const tools = toolNames(frontField(md, "tools"));
  if (/read-only|읽기 전용/i.test(desc)) {
    const writes = tools.filter((t) => WRITE_TOOLS.includes(t));
    if (writes.length) out[`AG2:${rel}`] = writes;
  }
  if (!/^\d+(?:\s+#.*)?$/.test(frontField(md, "maxTurns") || "")) out[`AG3:${rel}`] = ["maxTurns"];
  return out;
}

/** 첫 블록 주석(머리 주석). */
function headerComment(src) {
  const m = /^(?:#![^\n]*\n)?\s*(?:"use strict";\s*)?\/\*\*?([\s\S]*?)\*\//.exec(String(src || ""));
  return m ? m[1] : "";
}

/** CI1 — 머리 주석 «집행 조항:» 줄은 원장 조항 ID 목록만(· , 로 가름 · 설명은 다른 줄) · 글이 섞이거나 원장에 없는 ID 면 빚 키(부정 언급 추측은 꼴마다 새서 버림 · 재리뷰 3회차 R3-03). */
function checkerHeaderDebt(rel, src, ids) {
  return checkerHeaderBadTokens(src, ids) ? `CI1:${rel}` : null;
}

/** CI1 틀린 토큰 — 원장에 없는 토큰 목록(없으면 null) · 백틱·끝 마침표는 벗김 · ID 꼴은 원장 대조만(하이픈 ID · QA Q4-02·Q4-03). */
function checkerHeaderBadTokens(src, ids) {
  const set = asSet(ids);
  const line = /(?:집행 조항|재는 조항|enforces)[ \t]*[:：]([^\n]*)/i.exec(headerComment(src));
  if (!line) return ["(«집행 조항:» 줄 없음)"];
  const toks = line[1].replace(/\*\/\s*$/, "").split(/[·,]/).map((t) => t.trim().replace(/^`+|[`.]+$/g, "")) // 백틱·끝 마침표는 순서 무관(재리뷰 5회차 R5-05).filter(Boolean);
  if (!toks.length) return ["(빈 값)"];
  const bad = toks.filter((t) => !set.has(t));
  return bad.length ? bad : null;
}

/** CI1 새 빚 줄 설명 — 줄 자체가 없거나 비었으면 그 사실, 아니면 틀린 토큰(QA Q5-04). */
function checkerHeaderDetail(bad) {
  return bad.length === 1 && /^\(.*\)$/.test(bad[0]) ? bad[0].slice(1, -1) : `틀린 토큰: ${bad.join(" · ")}`;
}

/** scripts.check 체인의 도구 경로. */
function chainTools(check) {
  return [...String(check || "").matchAll(/node\s+(tools\/[\w.-]+\.js)/g)].map((m) => m[1]);
}

/** 워크플로 파일의 잡 이름 — jobs: 아래 첫 키의 들여쓰기와 같은 키(줄 끝 주석 · 들여쓰기 폭 무관 · 재리뷰 N-05). */
function workflowJobs(yml) {
  const out = [];
  let inJobs = false;
  let indent = null;
  for (const l of String(yml || "").replace(/\r\n/g, "\n").split("\n")) {
    if (/^jobs:\s*(?:#.*)?$/.test(l)) { inJobs = true; indent = null; continue; }
    if (!inJobs || !l.trim() || /^\s*#/.test(l)) continue;
    if (/^\S/.test(l)) { inJobs = false; continue; }
    const lead = /^\s+/.exec(l)[0].length; // 윗줄 /^\S/ 와 같은 문자 집합 — 탭·폼피드·NBSP 줄에서 null 로 죽던 길(재리뷰 3·4회차 R3-01)
    if (indent === null) indent = lead;
    const m = lead === indent && /^\s+([A-Za-z0-9_-]+):\s*(?:#.*)?$/.exec(l);
    if (m) out.push(m[1]);
  }
  return out;
}

/** TL1 — CLI 도구의 머리 주석 종료 코드 뜻 · --help 인자 처리(따옴표 친 낱말). 라이브러리는 대상 밖. */
function toolDebt(_rel, src) {
  const s = String(src || "");
  if (!/require\.main\s*===\s*module/.test(s)) return null;
  const miss = [];
  if (!/종료\s*코드|종료코드|exit code/i.test(headerComment(s))) miss.push("종료 코드");
  if (!/["'`]--help["'`]/.test(s)) miss.push("--help");
  return miss.length ? miss : null;
}

// TL4 값 — 부르는 훅 <이름> · CI 단계 <이름> · 없음+까닭(안내서 authoring-how 의 셋) · 한 줄 안에서만(다음 줄을 값으로 읽던 길 · 재리뷰 3회차 N-06)
// 이름 자리는 영문 이름(훅·잡·명령) — 부르는 훅은 바로 뒤(따옴표·백틱 허용) · CI 단계는 같은 줄 안 어디든
// 거부 낱말 목록(없음·안 …)은 감싸는 꼴마다 새서 버림(재리뷰 5회차 R5-03 · QA Q5-03)
const USAGE_LINE_RE = /쓰임[ \t]*측정[ \t]*[:：—-][ \t]*(?:부르는[ \t]*훅[ \t]+[`'"]?[A-Za-z0-9]|CI[ \t]*단계[^\n]*?[A-Za-z0-9]|없음[ \t]*[—(:·-][ \t]*[^\s)])/;

/** TL4 — 측정 기록을 안 쓰는 CLI 도구는 머리 주석에 무엇으로 쓰임을 재는지(«쓰임 측정»). */
function toolUsageDebt(src) {
  const s = String(src || "");
  if (!/require\.main\s*===\s*module/.test(s)) return false;
  if (/\brecord(Event|Checked|CheckedOncePerDay)\b|run-log/.test(s)) return false;
  return !USAGE_LINE_RE.test(headerComment(s));
}

/**
 * JS 주석만 공백으로 — maskCode 는 주석을 공백, 문자열 안쪽을 fill 로 채우니 fill "\0" 자리만 원문으로 되살림.
 * 줄 단위 추측·문자열 위 정규식은 두지 않음(재리뷰 5회차 R5-01·R5-02·QA Q5-01) — if(…) 뒤 정규식과 템플릿 ${} 안 주석은 maskCode 가 가름.
 */
function withoutComments(src) {
  const m = require("./check-exit-only-tests.js").maskCode(src, "\0");
  let out = "";
  for (let i = 0; i < src.length; i++) out += m[i] === "\0" || m[i] === src[i] ? src[i] : " ";
  return out;
}

/** HK5 — 짝 시험: 정확히 tests/<이름>.test.js, 또는 tests/<이름>-*·<이름>.* 시험이 그 훅 파일을 가리킴. */
function hookTestDebts(hookFiles, testFiles, readTest) {
  const tests = (testFiles || []).map((t) => path.basename(t)).filter((t) => t.endsWith(".test.js"));
  const pairs = (name) => tests.some((t) => {
    if (t === `${name}.test.js`) return true;
    if (!t.startsWith(name) || !/^[.-]/.test(t.slice(name.length))) return false;
    if (typeof readTest !== "function") return true;
    const esc = name.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
    return new RegExp(`(?:^|[/"'\`\\s])${esc}\\.js\\b`).test(withoutComments(String(readTest(`tests/${t}`) || ""))); // bash-guard.js 가 guard 짝으로 세지던 길(재리뷰 N-04) · 주석 속 경로 제외(3회차 R3-04)
  });
  return (hookFiles || []).filter((h) => !pairs(path.basename(h, ".js"))).map((h) => `HK5:${h}`);
}

/** 제목 → GitHub 꼴 앵커(소문자 · 글자·숫자·공백·하이픈만 · 공백은 하이픈). */
function headingSlug(h) {
  return String(h).trim().toLowerCase().replace(/[^\p{L}\p{N}\s-]/gu, "").replace(/\s/g, "-");
}

/** RU1 둘째 문장 — 한 조항 안에 등록 칸 풀이(Guide:)와 재는 검사(enforce: tools/…js) · 링크 제목이 실제로 있나. */
function authoringFileProblem(rel, text, howText) {
  const slugs = new Set([...String(howText || "").matchAll(/^#{1,6}\s+(.+)$/gm)].map((m) => headingSlug(m[1])));
  // 조항 하나(gt 앵커부터 다음 앵커 전) 단위 — 형식 v2 밖 낱글은 rule-form-check 가 막음
  const blocks = String(text || "").split(/<!--\s*gt:[A-Za-z0-9]+\s*-->/).slice(1);
  const hit = blocks.find((b) => /^\s+Guide:\s*\S*authoring-how\.md#/m.test(b) && /enforce:[^\n]*tools\/[\w.-]+\.js/.test(b));
  if (!hit) return `${rel}: 등록 칸 풀이(Guide: …authoring-how.md#…)와 그 칸을 재는 검사(enforce: tools/<이름>.js)를 함께 단 조항이 없습니다(RU1)`;
  const anchor = decodeURIComponent(/authoring-how\.md#([^)\s]+)/.exec(hit)[1]);
  return slugs.has(anchor) ? null : `${rel}: 링크한 제목 #${anchor} 가 authoring-how.md 에 없습니다(RU1)`;
}

/** 래칫(ci-check 기준선 조항) — 새 빚(grew)과 고쳐졌는데 남은 기준선(stale). */
function ratchet(current, baseline) {
  const grew = [];
  const stale = [];
  const base = baseline || {};
  for (const [k, items] of Object.entries(current || {})) for (const it of items) if (!(base[k] || []).includes(it)) grew.push(`${k} → ${it}`);
  for (const [k, items] of Object.entries(base)) for (const it of items) if (!((current || {})[k] || []).includes(it)) stale.push(`${k} → ${it}`);
  return { grew, stale };
}

/** 기준선 내리기 — 기준선이 있어야 하고 새 빚이 있으면 거부(올리기는 사람이 손으로). */
function lowerBaseline(current, baseline) {
  if (!baseline || typeof baseline !== "object") throw new Error("기준선이 없습니다 — 첫 기준선은 --init-baseline 으로 만듭니다(내리기로 만들면 지금 빚이 통째로 올라감)");
  const { grew } = ratchet(current, baseline);
  if (grew.length) throw new Error(`기준선을 올리는 빚 ${grew.length}건 — 올리기는 사람이 손으로 정합니다: ${grew.join(" · ")}`);
  return JSON.parse(JSON.stringify(current));
}

// ── 입출력 ──────────────────────────────────────────────────────────────────

/** 파일 읽기 — 없으면 null. */
function readOr(root, rel) {
  try { return fs.readFileSync(path.join(root, rel), "utf8"); } catch { return null; }
}

/** JSON 읽기 — 없으면 null · 깨졌으면 던짐(조용한 통과 금지). */
function readJson(root, rel) {
  const t = readOr(root, rel);
  return t === null ? null : JSON.parse(t);
}

/** 폴더 안 파일 이름(없으면 빈 목록). */
function listDir(root, rel) {
  try { return fs.readdirSync(path.join(root, rel)); } catch { return []; }
}

/** 한 레포의 조항 ID — ground-truth 원장 + rules/ 아래 gt 앵커(재귀). */
function repoClauseIds(root, ids) {
  for (const line of String(readOr(root, "docs/eval/ground-truth.jsonl") || "").split("\n")) {
    const m = /"id"\s*:\s*"([^"]+)"/.exec(line);
    if (m) ids.add(m[1]);
  }
  const walk = (rel) => {
    for (const e of listDir(root, rel)) {
      const sub = `${rel}/${e}`;
      if (e.endsWith(".md")) for (const m of String(readOr(root, sub)).matchAll(/<!--\s*gt:([A-Za-z0-9]+)\s*-->/g)) ids.add(m[1]);
      else if (!e.includes(".")) walk(sub);
    }
  };
  walk("rules");
  return ids;
}

/** 소비 레포 장치 코드 — git 훅은 .husky/·.githooks/ · 레포 훅은 settings 등록 경로의 파일. */
function consumerSourceOf(base, id, entry) {
  const root = base.root;
  if (id.startsWith("git:")) return CONSUMER_GIT_HOOK_DIRS.map((d) => readOr(root, `${d}/${id.slice(4)}`)).filter(Boolean).join("\n");
  if (id.startsWith("ci:workflow:")) return readOr(root, `.github/workflows/${id.split(":")[2]}`) || "";
  const reg = base.regs[(entry && entry.via) || id];
  return [...((reg && reg.files) || [])].map((f) => readOr(root, f)).filter(Boolean).join("\n");
}

/** 장치 코드 — 훅은 hooks/<이름>.js 와 판정이 사는 tools/<이름>.js · git 훅 · 검사 도구 · 워크플로 파일. */
function sourceOf(root, id, entry, base) {
  if (base && base.consumer) return consumerSourceOf(base, id, entry);
  if (id.startsWith("git:")) return readOr(root, `hooks/git/${id.slice(4)}`) || "";
  if (id.startsWith("ci:workflow:")) return readOr(root, `.github/workflows/${id.split(":")[2]}`) || "";
  if (id.startsWith("ci:")) return readOr(root, `tools/${id.slice(3)}.js`) || "";
  const names = [id, entry && entry.via].filter(Boolean);
  return names.flatMap((n) => [readOr(root, `hooks/${n}.js`), readOr(root, `tools/${n}.js`)]).filter(Boolean).join("\n");
}

/** 등록부 항목 판정을 빚·틀린 값에 더함. */
function judgeEntries(entries, base, acc) {
  for (const [id, entry] of Object.entries(entries || {})) {
    const kind = id.startsWith("git:") ? "git" : id.startsWith("ci:") ? "ci" : "hook";
    const reg = kind === "hook" ? base.regs[(entry && entry.via) || id] || null : null;
    const r = entryProblems(id, entry, { ...base, kind, reg, regsKnown: base.regsKnown, source: sourceOf(base.root, id, entry, base) });
    if (r.missing.length) acc.debts[`registry:${id}`] = r.missing;
    acc.invalid.push(...r.invalid);
  }
}

/**
 * 레포의 git 추적 파일(레포 상대 · / 구분) — git 밖이면 null(파일시스템 그대로) · git 오류는 던짐(조용한 통과 금지).
 * 추적 안 된 장치를 로컬 기준선에 얼리면 CI 체크아웃엔 없어 «기준선 낡음» 빨강이 나던 길(리뷰 C-07 · 선례 vendored-copy-check).
 */
function trackedFiles(root, run = gitRun) {
  const r = run(["-C", root, "ls-files", "-z"]);
  if (r.error) throw new Error(`git 을 못 돌려 추적 파일을 확인 못 합니다(${r.error.message})`);
  if (r.status !== 0) {
    if (/not a git repository/i.test(String(r.stderr || ""))) return null;
    throw new Error(`git ls-files 가 실패했습니다 — ${String(r.stderr || "").trim().split("\n")[0]}`);
  }
  return new Set(String(r.stdout).split("\0").filter(Boolean));
}

const isTracked = (tracked, rel) => !tracked || tracked.has(rel);

/** 폴더들의 git 훅 id — 파일만 · _ 폴더(husky 내부)·점 든 이름(README 등) 제외 · tracked 가 있으면 추적 파일만. */
function gitHookIds(root, dirs, tracked) {
  const ids = new Set();
  for (const d of dirs) {
    for (const f of listDir(root, d)) {
      if (f.startsWith("_") || f.includes(".") || !isTracked(tracked, `${d}/${f}`)) continue;
      try { if (fs.statSync(path.join(root, d, f)).isFile()) ids.add(`git:${f}`); } catch { /* 사라진 파일 */ }
    }
  }
  return [...ids];
}

/** 워크플로 잡 id — ci:workflow:<파일>:<잡> · tracked 가 있으면 추적 파일만 · overlay = 곧 생길 파일(경로 → 내용 · 배선 도구의 첫 기준선). */
function workflowJobIds(root, tracked, overlay = {}) {
  const dir = ".github/workflows";
  const planned = Object.keys(overlay).filter((rel) => path.posix.dirname(rel) === dir).map((rel) => path.posix.basename(rel));
  return [...new Set([...listDir(root, dir), ...planned])].sort().filter((f) => /\.ya?ml$/.test(f) && isTracked(tracked, `${dir}/${f}`))
    .flatMap((f) => workflowJobs(overlay[`${dir}/${f}`] ?? readOr(root, `${dir}/${f}`)).map((j) => `ci:workflow:${f}:${j}`));
}

/** 등록부에 없는 장치 → «등록» 빚. */
function markUnregistered(ids, devices, debts) {
  for (const id of ids) if (!(devices || {})[id]) debts[`registry:${id}`] = ["등록"];
}

/** devkit 장치 중 등록부에 없는 git 훅·CI 단계(scripts.check · 워크플로 잡) → «등록» 빚. */
function unregisteredDevices(root, devices, debts) {
  const pkg = readJson(root, "package.json") || {};
  const ci = chainTools(pkg.scripts && pkg.scripts.check).map((t) => `ci:${path.basename(t, ".js")}`);
  markUnregistered([...gitHookIds(root, ["hooks/git"]), ...ci, ...workflowJobIds(root)], devices, debts);
}

/** 소비 레포 장치 중 등록부에 없는 settings 레포 훅 · .husky/·.githooks/ git 훅 · 워크플로 잡 → «등록» 빚(설계 PR 2a). */
function unregisteredConsumerDevices(root, devices, regs, debts, tracked, overlay) {
  markUnregistered([...Object.keys(regs || {}), ...gitHookIds(root, CONSUMER_GIT_HOOK_DIRS, tracked), ...workflowJobIds(root, tracked, overlay)], devices, debts);
}

/** 도구 빚 — TL1·TL4. */
function toolDebts(root, debts) {
  for (const f of listDir(root, "tools").filter((x) => x.endsWith(".js"))) {
    const src = readOr(root, `tools/${f}`);
    const miss = toolDebt(`tools/${f}`, src);
    if (miss) debts[`TL1:tools/${f}`] = miss;
    if (toolUsageDebt(src)) debts[`TL4:tools/${f}`] = ["쓰임 측정"];
  }
}

/** devkit 부품 규칙 빚 — AG2·AG3·CI1·TL1·TL4·HK5. */
function componentDebts(root, ids, debts, details = {}) {
  for (const f of listDir(root, "agents").filter((x) => x.endsWith(".md"))) Object.assign(debts, agentDebts(`agents/${f}`, readOr(root, `agents/${f}`)));
  const pkg = readJson(root, "package.json") || {};
  for (const rel of chainTools(pkg.scripts && pkg.scripts.check)) {
    const src = readOr(root, rel);
    const bad = src === null ? null : checkerHeaderBadTokens(src, ids);
    if (!bad) continue;
    debts[`CI1:${rel}`] = ["조항 ID"]; // 기준선 값은 고정 · 틀린 토큰은 details 로(QA Q4-02)
    details[`CI1:${rel}`] = checkerHeaderDetail(bad);
  }
  toolDebts(root, debts);
  const hooks = listDir(root, "hooks").filter((x) => x.endsWith(".js")).map((x) => `hooks/${x}`);
  for (const k of hookTestDebts(hooks, listDir(root, "tests"), (rel) => readOr(root, rel))) debts[k] = ["짝 시험"];
}

/** RU1 위반 — rules/common/authoring/*.md 마다(기준선 없음). */
function authoringProblems(root) {
  const dir = "rules/common/authoring";
  const how = readOr(root, "rules/common/guides/authoring-how.md");
  return listDir(root, dir).filter((f) => f.endsWith(".md")).map((f) => authoringFileProblem(`${dir}/${f}`, readOr(root, `${dir}/${f}`), how)).filter(Boolean);
}

/** 플러그인 공통 조항 ID(정렬 · 중복 없음) — CI 사본 옆 devkit-clause-ids.json 을 쓰는 값. */
function pluginClauseIds() {
  return [...repoClauseIds(ROOT, new Set())].sort();
}

/** 공통 조항 — 도구 옆 목록 파일이 있으면 그것(CI 사본) · 없으면 devkit 원장·규칙. */
function addPluginClauses(ids) {
  const snap = readJson(__dirname, PLUGIN_CLAUSES_FILE);
  if (snap) { for (const id of snap.ids || []) ids.add(id); return ids; }
  return repoClauseIds(ROOT, ids);
}

/** 판정 바탕 — 조항 ID(소비 레포는 플러그인 공통 조항까지) · 탈출구 명부. */
function judgeBase(root, consumer) {
  const ids = repoClauseIds(root, new Set());
  if (consumer) addPluginClauses(ids);
  let markers = [];
  try { markers = [...require("./escape-markers.js").ESCAPE_MARKERS]; } catch { /* 명부 없이 */ }
  return { root, consumer, clauseIds: ids, readText: (rel) => readOr(root, rel), escapeMarkers: markers, regs: {}, regsKnown: !consumer };
}

/** 소비 레포 판정 — settings.json 이 있으면 훅 등록을 읽어 대조하고 장치 목록을 «등록» 빚으로. */
/** opts.overlay = 곧 생겨 커밋될 파일(경로 → 내용 · 배선 도구의 첫 기준선을 CI 체크아웃과 같은 목록으로) · opts.registry = 디스크에 아직 없는 등록부 */
function collectConsumer(root, base, acc, opts = {}) {
  const tracked = trackedFiles(root);
  const overlay = opts.overlay || {};
  if (tracked) for (const rel of Object.keys(overlay)) tracked.add(rel);
  const settings = isTracked(tracked, CONSUMER_SETTINGS) ? readJson(root, CONSUMER_SETTINGS) : null;
  acc.unnamedHooks = [];
  if (settings) {
    base.regs = hookRegistrations([settings], { consumer: true });
    base.regsKnown = true;
    acc.hookRegistrationsChecked = true;
    acc.unnamedHooks = [...base.regs.unnamed];
  }
  const reg = readJson(root, CONSUMER_REGISTRY) || opts.registry || null;
  if (!reg) return { ...acc, registryMissing: true };
  judgeEntries(reg.devices, base, acc);
  unregisteredConsumerDevices(root, reg.devices, base.regs, acc.debts, tracked, overlay);
  return acc;
}

/** 레포 하나를 판정 — { debts, invalid, registryMissing }. */
function collect(root, opts) {
  const consumer = !!(opts && opts.consumer);
  const acc = { debts: {}, details: {}, invalid: [], registryMissing: false, hookRegistrationsChecked: !consumer }; // JSON 에도 «대조 안 함»(재리뷰 3회차 R3-02)
  const base = judgeBase(root, consumer);
  if (consumer) return collectConsumer(root, base, acc, opts);
  const ledger = readJson(root, DEVKIT_LEDGER) || {};
  // Stop 은 묶음 실행기 한 칸이라 펼친 뷰로 읽는다 — 안 그러면 Stop 훅 18개가 Stop 이벤트로 안 잡혀 stopRepeat 같은 의무가 조용히 사라짐
  const hooksJson = readJson(root, "hooks/hooks.json");
  const hooksView = hooksJson ? require("./stop-registry.js").expandStop(hooksJson, { root, keepRunner: true }) : hooksJson;
  base.regs = hookRegistrations([hooksView, readJson(root, "hooks/hooks.codex.json")]);
  judgeEntries(ledger.roles, base, acc);
  judgeEntries(ledger.devices, base, acc);
  unregisteredDevices(root, ledger.devices, acc.debts);
  componentDebts(root, base.clauseIds, acc.debts, acc.details);
  acc.invalid.push(...hookTypeViolations(ledger.roles, base.regs), ...authoringProblems(root));
  return acc;
}

const HELP = `사용: node tools/check-component-standard.js [--repo <dir>] [--json] [--lower-baseline | --init-baseline]
  만들기 규칙(rules/common/authoring/)을 등록부·부품마다 잽니다.
  --repo <dir>      소비 레포 모드(${CONSUMER_REGISTRY})
  --json            결과를 JSON 으로
  --lower-baseline  고쳐진 빚을 기준선에서 지움(내리기만)
  --init-baseline   첫 기준선 만들기(이미 있으면 거부)
종료 코드: 0 통과 · 1 판정 실패(새 빚 · 기준선 낡음 · 틀린 값) · 2 사용 오류(모르는 인자 · 없는 폴더 · 기준선 올리기·없이 내리기·덮어쓰기 ·
  init 때 git 없음·오류·얕은 클론이라 기준선 이력을 못 봄)`;

/** 인자 해석 — 모르는 인자·값 없는 --repo·같이 쓴 두 기준선 인자는 null(조용한 기본값 금지). */
function parseArgs(argv) {
  const o = { repo: null, json: false, lower: false, init: false, help: false };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--json") o.json = true;
    else if (a === "--lower-baseline") o.lower = true;
    else if (a === "--init-baseline") o.init = true;
    else if (a === "--help" || a === "-h") o.help = true;
    else if (a === "--repo" && argv[i + 1] && !argv[i + 1].startsWith("--")) o.repo = path.resolve(argv[++i]);
    else return null;
  }
  return o.lower && o.init ? null : o;
}

/** 기준선 낡음 줄의 내리기 명령 — 소비 레포면 --repo 까지. */
function lowerCommand(repo) {
  return repo ? `node <devkit>/tools/check-component-standard.js --repo ${repo} --lower-baseline` : "node tools/check-component-standard.js --lower-baseline";
}

/** 결과 글 — 빠짐없이 나열(절단 없음). */
function report(r, rat, baselineRel, repo) {
  const lines = [];
  if (r.registryMissing) lines.push(`ℹ 등록부 ${CONSUMER_REGISTRY} 가 없습니다 — 판정 대상 0(배선 PR 이 깝니다)`);
  else if (repo && !r.hookRegistrationsChecked) lines.push(`ℹ ${CONSUMER_SETTINGS} 이 없어 소비 레포 모드는 hooks.json 등록 대조 안 함(onFailure·timeout·이벤트) — 칸 채움·조항·시험만 잽니다`);
  if ((r.unnamedHooks || []).length) {
    lines.push(`ℹ 이름 없는 훅 등록 ${r.unnamedHooks.length}건 — 명령에 레포 안 스크립트 경로가 없어 등록부와 대조 못 함(레포 밖 경로·인라인 명령):`);
    for (const u of r.unnamedHooks) lines.push(`  · ${u.event}: ${u.command}`);
  }
  for (const m of r.invalid) lines.push(`✗ 틀린 값 — ${m}`);
  const detail = (g) => { const d = (r.details || {})[g.split(" → ")[0]]; return d ? ` · ${d}` : ""; };
  for (const g of rat.grew) lines.push(`✗ 새 빚 — ${g}${detail(g)}`);
  for (const s of rat.stale) lines.push(`✗ 기준선 낡음(고쳐졌는데 남음) — ${s} · 내리기: ${lowerCommand(repo)}`);
  const debtCount = Object.values(r.debts).reduce((n, v) => n + v.length, 0);
  lines.push(`${lines.some((l) => l.startsWith("✗")) ? "✗" : "✓"} 만들기 규칙 — 빚 ${debtCount}건(기준선 ${baselineRel}) · 틀린 값 ${r.invalid.length}건`);
  return lines.join("\n");
}

function isDir(p) {
  try { return fs.statSync(p).isDirectory(); } catch { return false; }
}

/** 기준선이 이 체크아웃 이력에 한 번이라도 커밋됐나 — git 밖이면 거짓(첫 기준선) · git 오류·없음·얕은 클론은 던짐(실패 때 올리기 가드가 열리던 길 · QA Q3-07). */
function everCommitted(root, rel, run = gitRun) {
  const shallow = run(["-C", root, "rev-parse", "--is-shallow-repository"]);
  if (shallow.error || shallow.status === null) throw new Error(`git 을 못 돌려 기준선 이력을 확인 못 합니다(${shallow.error ? shallow.error.message : "중단"})`);
  if (shallow.status !== 0) {
    if (/not a git repository/i.test(String(shallow.stderr || ""))) return false;
    throw new Error(`git 이 기준선 이력을 못 읽습니다 — ${String(shallow.stderr || "").trim().split("\n")[0]}`);
  }
  if (String(shallow.stdout).trim() === "true") throw new Error("얕은 클론이라 기준선 이력을 다 볼 수 없습니다 — 전체 이력에서 init 하세요");
  const r = run(["-C", root, "log", "--all", "-1", "--format=%H", "--", rel]);
  if (r.error || r.status !== 0) throw new Error(`git log 가 실패해 기준선 이력을 확인 못 합니다(${r.error ? r.error.message : r.status})`);
  return String(r.stdout).trim() !== "";
}

/** git 실행 — C 로케일 고정(«git 밖»을 stderr 영어 문구로 가르므로 번역된 git 에서 흔들리던 길 · 재리뷰 4회차 R4-01 · 선례 proposal-stub). */
function gitRun(args, spawn = require("child_process").spawnSync) {
  return spawn("git", args, { encoding: "utf8", env: { ...process.env, LC_ALL: "C" } });
}

/** 기준선 쓰기(init·lower) — 실패면 사용 오류 문구. */
function writeBaseline(root, baselineRel, o, debts, saved) {
  const abs = path.join(root, baselineRel);
  if (o.init && saved !== null) throw new Error(`기준선 ${baselineRel} 이 이미 있습니다 — 내리기는 --lower-baseline · 올리기는 사람이 손으로`);
  if (o.init && everCommitted(root, baselineRel)) throw new Error(`기준선 ${baselineRel} 이 git 이력에 있습니다 — 지우고 다시 만드는 것은 올리기라 사람이 손으로(QA Q2-07)`);
  const next = o.init ? JSON.parse(JSON.stringify(debts)) : lowerBaseline(debts, saved && saved.debts);
  fs.mkdirSync(path.dirname(abs), { recursive: true });
  fs.writeFileSync(abs, JSON.stringify({ why: "만들기 규칙 래칫 기준선 — 늘리기는 사람이 손으로 · 내리기는 --lower-baseline", debts: next }, null, 2) + "\n");
}

/** 종료 코드를 돌려줌 — process.exit 는 파이프 출력을 64KB 에서 끊음(실측 2026-11-27). */
function main(argv) {
  const o = parseArgs(argv);
  if (!o) { console.error(HELP); return 2; }
  if (o.help) { console.log(HELP); return 0; }
  if (o.repo && !isDir(o.repo)) { console.error(`✗ --repo 폴더가 없습니다(폴더가 아님 포함): ${o.repo}`); return 2; }
  const root = o.repo || ROOT;
  const baselineRel = o.repo ? CONSUMER_BASELINE : DEVKIT_BASELINE;
  const r = collect(root, { consumer: !!o.repo });
  const saved = readJson(root, baselineRel);
  if (o.lower || o.init) {
    try { writeBaseline(root, baselineRel, o, r.debts, saved); } catch (e) { console.error(`✗ ${e.message}`); return 2; }
  }
  const rat = ratchet(r.debts, o.lower || o.init ? r.debts : (saved && saved.debts) || {});
  if (o.json) console.log(JSON.stringify({ ...r, ...rat }, null, 2));
  else console.log(report(r, rat, baselineRel, o.repo));
  return r.invalid.length || rat.grew.length || rat.stale.length ? 1 : 0;
}

module.exports = {
  roleKind, requiredFields, filled, entryProblems, judgeEntryJson, hookRegistrations, hookTypeViolations, agentDebts,
  checkerHeaderDebt, checkerHeaderBadTokens, checkerHeaderDetail, chainTools, workflowJobs, toolDebt, toolUsageDebt, hookTestDebts, authoringFileProblem, ratchet,
  lowerBaseline, collect, report, parseArgs, everCommitted, gitRun, pluginClauseIds, HELP, LAYERS, BLOCK_FIELDS, LIGHT_FIELDS,
  PLUGIN_CLAUSES_FILE, CONSUMER_REGISTRY, CONSUMER_BASELINE,
};

if (require.main === module) process.exitCode = main(process.argv.slice(2));
