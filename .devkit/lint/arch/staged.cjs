"use strict";
/**
 * devkit arch staged — 이번 커밋이 새로 만든 의존이 레포 구조 선언을 어기면 막는 판정(설계서 §4.2 · 조항 AR0·AR2·AR3·AR4·AR6).
 *
 * 판정 단위 = 파일 → 대상 간선(줄 아님) — import 줄 이동·재포맷은 새 의존 아님.
 * 새 것 = 바뀐 파일의 스테이징 내용과 HEAD 내용을 «스테이징한 선언» 하나로 함께 재서 HEAD 쪽에 없던 위반만(D1 · 계획 결정 5c —
 *   선언만 바꾼 커밋은 안 막힘). 이름 바꾼 대상은 옛 경로를 새 경로로 옮겨 대조.
 * 순환(AR0) = 커밋 전후 그래프의 강결합 묶음 비교 — 전에는 다른 묶음이던 두 파일이 이번 간선으로 한 묶음이 되면 새 순환.
 *   타입 전용 import(`if TYPE_CHECKING:` · `import type`)는 실행 의존이 아니라 순환에서 뺌(층 방향엔 셈).
 * 읽는 자리 = git 인덱스(커밋될 내용)와 HEAD — 작업트리 안 봄.
 * 선언 없음 = AR0 만(새 순환 · 진입점 역참조) · 백엔드 파일만(판정 = resolve.isBackendBy).
 * 못 푼 import = 미판정(막지도 통과로 세지도 않고 보고 · 계획 결정 8) · 시험 파일 = 판정 밖.
 * Java·Kotlin 에서 패키지로만 찾은 대상(클래스 이름 ≠ 파일 이름) = 간선 없음 · 층 판정은 import 하나마다 패키지 파일 전부의 판정이 같을 때만(갈리면 미판정 · pkgFact).
 *   기존 위반 대조 = 규칙 + 대상 파일 또는 규칙 + import 이름(judgeFile) · 꺼낸 클래스의 새 파일은 HEAD 에서 그 클래스를 선언한 파일을 옛 짝으로.
 * 예외 = 그 import 문 줄의 `devkit-arch: allow <이유>` — 이유 없으면 AR4 위반(계획 결정 9).
 * hybrid 모듈 입구 기본값(entry 없음) — 그 모듈 구조 지도의 응용 층(decl APP_LAYER_NAMES)과 ports · clean·layered 같음 · 응용 층 이름이 없으면 선언 형식 오류.
 * 순환 «설명됨» = 이번에 보고되는 층·진입점 위반 간선이 그 고리에 있을 때만(기존·예외 처리된 위반은 설명 못 함 · 리뷰 P-02).
 * 자립 모듈 — lint-sync 가 소비 레포 .devkit/lint/arch/ 로 복사(devkit tools/ require 금지).
 */
const D = require("./decl.cjs");
const R = require("./resolve.cjs");

const RULE_OF = { layered: "AR2", clean: "AR3" };

// ── 층 판정(순수) ───────────────────────────────────────────────────────

const firstLayer = (hits) => hits.find((h) => h !== "(shared)");

/** 같은 지도 안 두 파일의 층 판정 · 위반이면 문구, 아니면 null */
function judgeLayer(style, spec, sHits, tHits) {
  const sName = firstLayer(sHits), tName = firstLayer(tHits);
  const tShared = tHits.includes("(shared)");
  if (sHits.includes("(shared)") && !sName) return tName && !tShared ? `shared 가 «${tName}» 층을 import — shared 는 다른 층을 부르지 않음` : null;
  if (!sName || !tName || tShared) return null;
  const names = spec.layers.map((l) => l.name);
  const i = names.indexOf(sName), j = names.indexOf(tName);
  if (i === j) return null;
  if (style === "clean") return j > i ? `바깥 의존 — 안쪽 «${sName}» 이 바깥 «${tName}» 을 import(clean 은 바깥 → 안만)` : null;
  if (j < i) return `역방향 — «${sName}» 이 위 층 «${tName}» 을 import(layered 는 위 → 아래만)`;
  if (j > i + 1 && spec.allowSkip === false) return `층 건너뜀 — «${sName}» → «${tName}»(사이 층 ${names.slice(i + 1, j).join("·")} · allowSkip false)`;
  return null;
}

/** hybrid 모듈 사이 — 대상 모듈의 공개 입구인가 · entry 없으면 그 구조 지도의 응용 층과 ports(계획 결정 5b · clean·layered 같음) */
function moduleEntryOk(root, tMod, tRel, tfs) {
  const mod = (root.modules || []).find((m) => m.name === tMod);
  if (mod && Array.isArray(mod.entry)) return mod.entry.some((g) => D.globTest(g, tRel));
  if (!tfs.spec) return false;
  if ((tfs.spec.ports || []).some((g) => D.globTest(g, tRel))) return true;
  const app = D.appLayerOf(tfs.spec);
  return !!app && D.classify(tRel, tfs.spec).includes(app.name);
}

/** 선언 루트 안 간선 하나의 층·모듈 판정 → { rule, message } | null */
function layerFact(decl, sIn, tRepoRel) {
  const tIn = D.rootOf(tRepoRel, decl);
  if (!tIn || tIn.root !== sIn.root) return null;
  const root = sIn.root;
  const sfs = D.fileSpec(sIn.rel, root), tfs = D.fileSpec(tIn.rel, root);
  const sMod = sfs.modules[0], tMod = tfs.modules[0];
  if (root.style === "hybrid" && tMod && tMod !== sMod) {
    return moduleEntryOk(root, tMod, tIn.rel, tfs) ? null : { rule: "AR6", message: `다른 모듈 «${tMod}» 의 안쪽을 직접 import — 그 모듈의 공개 입구(entry)로만` };
  }
  if (!sfs.spec || sfs.style !== tfs.style) return null;
  const msg = judgeLayer(sfs.style, sfs.spec, D.classify(sIn.rel, sfs.spec), D.classify(tIn.rel, sfs.spec));
  return msg ? { rule: RULE_OF[sfs.style], message: msg } : null;
}

/** 금지 외부 패키지 → { rule, message, pkg } | null */
function externalFact(sIn, name) {
  if (!sIn) return null;
  const sfs = D.fileSpec(sIn.rel, sIn.root);
  if (!sfs.spec) return null;
  const layer = firstLayer(D.classify(sIn.rel, sfs.spec));
  const banned = (layer && sfs.spec.forbiddenExternal && sfs.spec.forbiddenExternal[layer]) || [];
  const pkg = banned.find((p) => name === p || name.startsWith(p + ".") || name.startsWith(p + "/"));
  return pkg ? { rule: RULE_OF[sfs.style], pkg, message: `«${layer}» 층이 금지 외부 패키지 «${pkg}» 를 import(선언 forbiddenExternal)` } : null;
}

const PKG_SPLIT_WHY = "클래스 이름 ≠ 파일 이름 — 패키지 파일들의 층 판정이 갈려 대상 클래스의 층을 못 정함(패키지로만 찾음)";
const PKG_EMPTY_WHY = "클래스 이름 ≠ 파일 이름 — 패키지에 이 파일 말고 판정할 소스가 없어 대상 클래스의 층을 못 정함(패키지로만 찾음)";

/**
 * 패키지로만 찾은 JVM import 하나의 층 판정 — 그 패키지 파일 전부에 layerFact(AR6 입구 포함)를 돌려 규칙이 모두 같을 때만 판정(4a R2-01 처방 ·
 *   대표 파일 하나로 정하던 P-01 거짓 차단을 피함) · 갈리면 미판정 · 진입점 역참조는 안 봄(최상위 함수 import 가 진입점 패키지로 걸림) ·
 *   규칙은 같아도 문구가 다르면(대상 층이 갈린 패키지가 전부 위반) 걸린 문구를 모두 실음 — 첫 파일의 층만 말하지 않음(리뷰 C-07)
 * @returns {{ fact: object|null } | { why: string }} why = 미판정 이유(층이 갈림 · 판정할 다른 소스가 없음)
 */
function pkgFact(decl, sIn, p) {
  const files = p.files.filter((f) => !R.isTest(f));
  if (!files.length) return { why: PKG_EMPTY_WHY };
  const each = files.map((f) => layerFact(decl, sIn, f));
  const rule = (x) => (x ? x.rule : "");
  if (!each.every((x) => rule(x) === rule(each[0]))) return { why: PKG_SPLIT_WHY };
  const messages = [...new Set(each.filter(Boolean).map((x) => x.message))];
  return { fact: each[0] && messages.length > 1 ? { ...each[0], message: `패키지 «${p.name}» 는 파일마다 대상 층이 다르나 모두 위반 — ${messages.join(" / ")}` } : each[0] };
}

/**
 * 파일 하나의 위반 사실 — 간선마다 하나(층·모듈 → 진입점 순) + 패키지로만 찾은 JVM import 하나마다 하나
 * @returns {{ facts: object[], analysis: object }} fact = { rule, target, line, startLine, endLine, message, names? }
 *   names = 그 사실을 낸 JVM import 이름들(기존 위반 대조 키 · judgeFile) · analysis.pkgs[].split = 층이 갈려 미판정
 */
function factsOf(tree, decl, rel, text) {
  const analysis = R.analyze(tree, decl, rel, text);
  const sIn = D.rootOf(rel, decl);
  const facts = [];
  const at = (e) => ({ line: e.line, startLine: e.startLine, endLine: e.endLine });
  for (const e of analysis.edges) {
    if (R.isTest(e.to)) continue;
    const f = (sIn && layerFact(decl, sIn, e.to)) || (R.isEntry(tree, e.to) && !R.isEntry(tree, rel) ? { rule: "AR0", message: `진입점 역참조 — 진입점 «${e.to}» 를 import(진입점은 조립만, 다른 코드가 되부르지 않음)` } : null);
    if (f) facts.push({ ...f, target: e.to, ...at(e), ...(e.names ? { names: e.names } : {}), ...(e.sites ? { sites: e.sites } : {}) });
  }
  for (const p of sIn ? analysis.pkgs : []) {
    const j = pkgFact(decl, sIn, p);
    if (j.why) { p.split = true; analysis.undecided.push({ file: rel, line: p.line, spec: p.name, key: nameKey(p), why: j.why }); }
    else if (j.fact) facts.push({ ...j.fact, target: `jvm:${nameKey(p)}`, ...at(p), names: [nameKey(p)] }); // 대상 = 파일이 아닌 import 이름(와일드카드는 끝 .*) — ext: 와 같은 접두사 꼴 · 대조 키 이름과 같은 글자라 명시 이름과 안 겹치고 이름 옮기기도 같은 이름을 받음(4-3 리뷰 C-05 · PR #2515 R6-01)
  }
  for (const x of analysis.exts) {
    const f = externalFact(sIn, x.name);
    if (f) facts.push({ rule: f.rule, message: f.message, target: `ext:${f.pkg}`, ...at(x), ...(R.langOf(rel) === "jvm" ? { names: [nameKey(x)] } : {}) });
  }
  return { facts, analysis };
}

// ── 순환 ────────────────────────────────────────────────────────────────

/** 순환 그래프에 넣는 간선 — 타입 전용은 뺌(패키지로만 찾은 JVM 대상은 간선이 아예 없음) */
const runtimeEdge = (e) => !e.typeOnly;

/** 백엔드 소스 전부의 실행 의존 그래프 → Map<파일, [간선]> · 상한 넘으면 null */
function buildGraph(tree, decl) {
  const nodes = [...tree.files.keys()].filter((f) => R.isSource(f) && R.isBackend(tree, decl, f));
  if (nodes.length > R.MAX_GRAPH_FILES) return null;
  tree.prefetch(nodes);
  const set = new Set(nodes);
  const adj = new Map();
  for (const n of nodes) adj.set(n, R.analyze(tree, decl, n, tree.text(n) || "").edges.filter((e) => runtimeEdge(e) && set.has(e.to)));
  return adj;
}

/** 강결합 묶음(Tarjan · 반복형 — 깊은 사슬에서 스택 넘침 방지) → Map<파일, 묶음 번호> */
function sccOf(adj) {
  const index = new Map(), low = new Map(), comp = new Map(), onStack = new Set(), stack = [];
  let next = 0, cid = 0;
  for (const start of adj.keys()) {
    if (index.has(start)) continue;
    const work = [[start, 0]];
    index.set(start, next); low.set(start, next); next++; stack.push(start); onStack.add(start);
    while (work.length) {
      const top = work[work.length - 1];
      const [v, i] = top;
      const out = adj.get(v) || [];
      if (i < out.length) {
        top[1]++;
        const w = out[i].to;
        if (!index.has(w)) { index.set(w, next); low.set(w, next); next++; stack.push(w); onStack.add(w); work.push([w, 0]); }
        else if (onStack.has(w)) low.set(v, Math.min(low.get(v), index.get(w)));
        continue;
      }
      work.pop();
      if (work.length) { const p = work[work.length - 1][0]; low.set(p, Math.min(low.get(p), low.get(v))); }
      if (low.get(v) !== index.get(v)) continue;
      for (let w; w !== v; ) { w = stack.pop(); onStack.delete(w); comp.set(w, cid); }
      cid++;
    }
  }
  return comp;
}

/** 묶음 안 최단 경로 from → to(BFS) */
function pathIn(adj, comp, from, to) {
  const prev = new Map([[from, null]]);
  const q = [from];
  while (q.length) {
    const v = q.shift();
    if (v === to) break;
    for (const e of adj.get(v) || []) if (comp.get(e.to) === comp.get(from) && !prev.has(e.to)) { prev.set(e.to, v); q.push(e.to); }
  }
  const out = [];
  for (let v = to; v !== null && v !== undefined; v = prev.get(v)) out.unshift(v);
  return out;
}

/** 바뀐 파일의 새 간선 중 새 순환을 만든 것 → fact[] · 그래프 상한 초과면 알림만 */
function cycleFacts(ctx, newEdges) {
  const nAdj = buildGraph(ctx.newTree, ctx.decl);
  const oAdj = buildGraph(ctx.oldTree, ctx.decl);
  if (!nAdj || !oAdj) { ctx.notices.push(`소스 파일이 ${R.MAX_GRAPH_FILES}개를 넘어 순환 판정을 못 함 — 확인 못 함`); return []; }
  return freshCycles(nAdj, oAdj, newEdges, ctx.renames);
}

const asMap = (x, val = (v) => v) => new Map(x instanceof Map ? [...x].map(([k, v]) => [k, val(v)]) : Object.entries(x || {}).map(([k, v]) => [k, val(v)]));

/**
 * 새 순환(순수) — 전에는 다른 묶음이던 두 파일을 이번 간선이 한 묶음으로 만들면 그 간선 · comp = 새 그래프 묶음 번호
 * @param nAdj·oAdj 커밋 후·전 그래프(파일 → [{ to, line }] · Map 또는 객체) @param newEdges 파일 → 이번에 생긴 대상(Set·배열)
 * @param renames 옛 경로 → 새 경로
 */
function freshCycles(nAdjIn, oAdjIn, newEdgesIn, renames = new Map()) {
  const nAdj = asMap(nAdjIn), oAdj = asMap(oAdjIn), newEdges = asMap(newEdgesIn, (v) => new Set(v));
  const nComp = sccOf(nAdj), oComp = sccOf(oAdj);
  const back = new Map([...renames].map(([o, n]) => [n, o]));
  const oldOf = (f) => back.get(f) || f;
  const sameOld = (a, b) => oComp.has(oldOf(a)) && oComp.has(oldOf(b)) && oComp.get(oldOf(a)) === oComp.get(oldOf(b));
  const facts = [];
  for (const [s, fresh] of newEdges) {
    for (const e of nAdj.get(s) || []) {
      if (!fresh.has(e.to) || nComp.get(e.to) !== nComp.get(s) || sameOld(s, e.to)) continue;
      const loop = [s, ...pathIn(nAdj, nComp, e.to, s).slice(0, -1), s];
      // sites = 같은 대상 import 의 모든 줄 · cycle = 순환 예외는 실행 import 줄만 봄 — 층 사실(factsOf)과 같이 둘 다 실어야 줄마다 예외 판정(리뷰 C-04 · S-12)
      facts.push({ rule: "AR0", cycle: true, file: s, comp: nComp.get(s), target: e.to, line: e.line, startLine: e.startLine, endLine: e.endLine, ...(e.sites ? { sites: e.sites } : {}), message: `새 순환 의존 — ${loop.join(" → ")}` });
    }
  }
  return facts;
}

// ── 예외 주석 ───────────────────────────────────────────────────────────

/**
 * 사실·간선의 예외 주석 → { allow, line } — 같은 대상 import 가 여러 줄(sites)이면 줄마다 봄: 주석 없는 줄 → 그 줄이 위반 ·
 *   이유 없는 주석 줄 → AR4 · 모든 줄에 이유가 있어야 예외(한 줄 주석이 다른 줄을 덮던 구멍 · 리뷰 S-12)
 */
function allowAt(text, f, { runtimeOnly = false } = {}) {
  const all = f.sites && f.sites.length ? f.sites : [f];
  // 순환 그래프는 실행 의존만(runtimeEdge) — 순환 예외도 실행 import 줄만 봄 · 층·진입점은 타입 전용도 위반(리뷰 PR #2541 C-02)
  const run = runtimeOnly ? all.filter((s) => !s.typeOnly) : all;
  const sites = run.length ? run : all;
  const at = (s) => allowOf(text, s.startLine || s.line, s.endLine || s.line);
  let bare = null;
  for (const s of sites) {
    const a = at(s);
    if (!a) return { allow: null, line: s.line };
    if (!a.reason && !bare) bare = { allow: a, line: s.line };
  }
  return bare || { allow: at(sites[0]), line: sites[0].line };
}

/** import 문 줄 범위의 `devkit-arch: allow <이유>` → { reason } | null(주석 없음) · reason 빈 글 = 이유 없음 */
function allowOf(text, from, to) {
  const lines = String(text).split("\n");
  for (let i = from; i <= to && i <= lines.length; i++) {
    const m = (lines[i - 1] || "").match(R.ALLOW);
    if (m) return { reason: m[1].replace(/\*\/\s*$/, "").replace(/^[\s:·—–-]+/, "").trim() };
  }
  return null;
}

// ── 본체 ────────────────────────────────────────────────────────────────

function openContext(root, since) {
  const top = R.git(root, ["rev-parse", "--show-toplevel"]).toString("utf8").trim();
  if (since) { // PR 범위 — 새 트리 = HEAD · 옛 트리 = 머지 기준점(기준 브랜치가 앞서 나간 만큼은 이 PR 몫이 아님)
    const { mergeBase, touched, renames } = R.rangeChanges(top, since);
    return { top, newTree: R.makeTree(top, R.treeFiles(top, "HEAD")), oldTree: R.makeTree(top, R.treeFiles(top, mergeBase)), touched, renames, notices: [] };
  }
  let hasHead = true;
  try { R.git(top, ["rev-parse", "--verify", "-q", "HEAD"]); } catch { hasHead = false; }
  const newTree = R.makeTree(top, R.treeFiles(top, "index"));
  const oldTree = R.makeTree(top, hasHead ? R.treeFiles(top, "HEAD") : new Map());
  const { touched, renames } = R.stagedChanges(top, hasHead);
  return { top, newTree, oldTree, touched, renames, notices: [] };
}

// ── JVM 이름 대조 ────────────────────────────────────────────────────────

/** 맨 앞 칸 클래스·인터페이스·object·enum·record 선언 이름 */
const JVM_TOP_DECL = /^(?:(?:public|private|internal|protected|abstract|open|final|sealed|data|enum|annotation|value|inline|static|fun)\s+)*(?:class|interface|object|record|enum|@interface)\s+([A-Za-z_]\w*)/gm;
const jvmClassesOf = (text) => new Set([...R.blankJvm(String(text)).matchAll(JVM_TOP_DECL)].map((m) => m[1]));

/** 사실·분석 항목의 JVM 대조 키 이름 — 와일드카드는 `.*` 를 단 key(R.jvmNameKey) · key 가 없으면(옛 꼴) name */
const nameKey = (p) => p.key || p.name;

/**
 * JVM 대조 키 이름(와일드카드는 끝 `.*`) → { canon, pkg, wild } — package 경계는 풀기와 같은 R.jvmSplit(커밋 전후 트리가 아는 package · 4-3 재리뷰 R2-01·R2-03·R3-01)
 * canon = package + 바로 뒤 조각(중첩 클래스·static 멤버·Q 클래스 멤버는 그 클래스 · 최상위 함수는 그 함수 · 4-3 리뷰 C-02) · 와일드카드는 `<package>.*` ·
 *   pkg = 명시 이름의 package · wild = 와일드카드의 package(명시 이름이면 null)
 */
function jvmNamer(ctx) {
  if (ctx.jvmName) return ctx.jvmName;
  let known = null; // 두 트리의 package 색인은 처음 이름을 풀 때에야 만듦 — JVM 이 아닌 파일만 바꾼 커밋은 Kotlin 을 안 읽음(리뷰 R3-02)
  const memo = new Map();
  ctx.jvmName = (name) => {
    if (!memo.has(name)) {
      known = known || new Set([...R.jvmKnownPkgs(ctx.oldTree), ...R.jvmKnownPkgs(ctx.newTree)]);
      const wildcard = String(name).endsWith(".*");
      const segs = (wildcard ? name.slice(0, -2) : String(name)).split(".");
      const s = R.jvmSplit(known, segs, wildcard);
      const pkg = s.pkg.join(".");
      memo.set(name, s.cls ? { canon: `${pkg}.${s.cls}`, pkg, wild: null } : { canon: `${pkg}.*`, pkg: null, wild: pkg });
    }
    return memo.get(name);
  };
  return ctx.jvmName;
}

/**
 * 이름 바꿈 → JVM import 이름 옮기기 — 옛·새 파일이 함께 선언한 클래스는 «옛 package.클래스 → 새 package.클래스»(파일 이름만 바꾼 커밋 · 4-3 리뷰 C-04) ·
 *   새 파일에서 사라진 옛 파일 이름 클래스만 «옛 package.옛 파일 이름 → 새 package.새 파일 이름» ·
 *   package 를 통째로 옮겼으면(커밋 뒤 옛 package 를 선언한 파일이 없음) «옛 package → 새 package»(4a R2-13)
 * @returns {(name:string)=>string}
 */
function jvmNameMover(ctx) {
  const exact = new Map(), prefix = new Map();
  const stem = (p) => p.replace(/^.*\//, "").replace(/\.[^.]+$/, "");
  for (const [o, n] of ctx.renames) {
    if (R.langOf(o) !== "jvm" || R.langOf(n) !== "jvm") continue;
    const oText = ctx.oldTree.text(o) || "", nText = ctx.newTree.text(n) || "";
    const op = R.jvmPackageOf(oText), np = R.jvmPackageOf(nText);
    const oc = jvmClassesOf(oText), nc = jvmClassesOf(nText);
    for (const c of oc) if (nc.has(c) && op !== np) exact.set(`${op}.${c}`, `${np}.${c}`);
    if (!nc.has(stem(o))) exact.set(`${op}.${stem(o)}`, `${np}.${stem(n)}`);
    if (op !== np && !R.jvmPkgIndex(ctx.newTree).has(op)) prefix.set(op, np);
  }
  const swap = (name, from, to) => (name === from || name.startsWith(`${from}.`) ? to + name.slice(from.length) : null);
  return (name) => {
    for (const [o, n] of exact) { const m = swap(name, o, n); if (m) return m; }
    for (const [o, n] of prefix) {
      const rest = name.startsWith(`${o}.`) ? name.slice(o.length + 1) : null;
      if (rest && (/^[A-Z]/.test(rest) || !rest.includes("."))) return `${n}.${rest}`;
    }
    return name;
  };
}

/** HEAD 파일의 커밋 뒤 경로 — 이름 바꿨으면 새 경로 */
const afterRel = (ctx, oldRel) => ctx.renames.get(oldRel) || oldRel;

/** HEAD 파일의 커밋 뒤 글 — 이름 바꿨으면 새 경로 · 지웠으면 빈 글 */
function afterText(ctx, oldRel) {
  const rel = afterRel(ctx, oldRel);
  return ctx.newTree.has(rel) ? ctx.newTree.text(rel) || "" : "";
}

/**
 * 새 파일(옛 경로 없음)의 옛 짝 — 이 파일의 맨 앞 칸 클래스를 HEAD 에서 다른 이름 파일이 선언했고 커밋 뒤 그 파일에선 빠졌으면 그 파일
 *   (한 파일 여러 클래스에서 클래스를 꺼냄 · 4a R5-01 D2·U2 — 꺼낸 클래스가 원래 쓰던 사용처를 그대로 import 하면 새 간선으로 셈)
 * 비용: HEAD 쪽 글은 package 색인이 한 번에 읽어 둠 · 커밋 뒤 글은 클래스가 겹치는 후보만 모아 한 번에 읽음(후보마다 git 한 번씩 부르지 않음 · 리뷰 C-08)
 */
function extractedFrom(ctx, rel, text) {
  if (R.langOf(rel) !== "jvm") return null;
  const mine = jvmClassesOf(text);
  const shared = [];
  for (const f of R.jvmPkgIndex(ctx.oldTree).get(R.jvmPackageOf(text)) || []) {
    if (f === rel) continue;
    const raw = ctx.oldTree.text(f) || "";
    if (![...mine].some((c) => raw.includes(c))) continue; // 선언한 클래스 이름은 글에 그대로 있음 — 파싱 전 값싼 거름
    const had = jvmClassesOf(raw);
    const common = [...mine].filter((c) => had.has(c));
    if (common.length) shared.push({ f, common });
  }
  ctx.newTree.prefetch(shared.map(({ f }) => afterRel(ctx, f)));
  const gone = ({ f, common }) => { const still = jvmClassesOf(afterText(ctx, f)); return common.some((c) => !still.has(c)); };
  const hit = shared.find(gone);
  return hit ? hit.f : null;
}

const EMPTY = { facts: [], analysis: { edges: [], pkgs: [], undecided: [] } };

/**
 * 옛 사실 하나의 대조 키 — 표준형 이름 · 명시 이름이면 그 package(«p:») · 와일드카드면 «w:» package
 * 새 사실은 matchKeys 로 맞춤: 명시 이름은 같은 이름 또는 그 package 의 옛 와일드카드 · 와일드카드는 같은 와일드카드 또는 그 package 의 옛 명시 이름
 *   (명시 import 여럿 ↔ `*` 재포맷 · IntelliJ 기본 5개 · 4-3 리뷰 C-02)
 */
function jvmKeys(rule, splits) {
  return splits.flatMap(({ canon, pkg, wild }) => (pkg ? [`${rule}|n:${canon}`, `${rule}|p:${pkg}`] : [`${rule}|n:${canon}`, `${rule}|w:${wild}`]));
}
function matchKeys(rule, { canon, pkg, wild }) {
  return pkg ? [`${rule}|n:${canon}`, `${rule}|w:${pkg}`] : [`${rule}|n:${canon}`, `${rule}|p:${wild}`];
}

/** 대상 칸 대조 키 — 파일·ext 대상만 · jvm: 대상은 이름 키(jvmKeys·matchKeys)가 읽음(글자만 같은 다른 이름과 안 겹치게 · 리뷰 R4-03) */
const targetKeys = (rule, target) => (String(target).startsWith("jvm:") ? [] : [`${rule}|f:${target}`]);

/**
 * 옛 짝이 커밋 뒤에도 가진 import 에 걸리는 새 이름인가 — 남은 import 는 저장 꼴(jvmKeys) · 새 이름은 조회 꼴(matchKeys):
 *   judgeFile 의 기존 위반 대조(existed)와 같은 방향 한 벌이라 명시 ↔ `*` 재포맷은 «아직 import 중» 으로 읽히고,
 *   옛 `*` 를 남은 클래스 명시 하나로 좁힌 것은 «아직 import 중» 이 아님(리뷰 PR #2560 C-01 · 옛 사실 단위로 반대 방향을 맞춰 거짓 차단)
 * 새 이름이 `*` 면 좁힘: 옛 짝이 같은 `*` 를 그대로 갖거나, 그 package 명시 이름을 남기되 잃은 이름이 없을 때만 kept
 *   (명시 이름 하나만 남겨도 `p:<pkg>` 로 걸려 `*` 로 꺼낸 새 파일을 거짓 차단 · 재리뷰 PR #2571 R2-01 · C-01 변형)
 * @param keptSplits 옛 짝 커밋 뒤 import 이름들의 풀린 이름
 * @param beforeSplits 옛 짝 커밋 전 import 이름들의 풀린 이름
 * @returns {(split: object) => boolean} 새 파일 이름(풀린 이름) → 옛 짝이 아직 그 이름을 부르면 true(= 옛 짝에서 물려받지 않음)
 */
function keptBy(keptSplits, beforeSplits = []) {
  const stored = new Set(jvmKeys("", keptSplits));
  const keptCanon = new Set(keptSplits.map((s) => s.canon));
  const lostIn = (pkg) => beforeSplits.some((s) => (s.pkg || s.wild) === pkg && !keptCanon.has(s.canon));
  return (split) => {
    if (split.pkg) return matchKeys("", split).some((k) => stored.has(k));
    if (stored.has(`|n:${split.canon}`) || stored.has(`|w:${split.wild}`)) return true;
    return stored.has(`|p:${split.wild}`) && !lostIn(split.wild);
  };
}

/**
 * 커밋 전 쪽 — 옛 경로, 없으면 꺼낸 클래스의 옛 짝(4-3 재리뷰 R2-04 · 커밋 뒤 글은 이름 바꾼 새 경로에서)
 *   옛 짝은 .kept 를 함께 돌려줌 — 옛 짝에 남은 import 에 걸리는 새 이름은 물려받지 않음(4-3 리뷰 C-03 · 남은 다른 클래스의 위반을 새로 써도 기존으로 세던 말없는 통과)
 */
function beforeOf(ctx, t, text) {
  if (t.from && ctx.oldTree.has(t.from)) return factsOf(ctx.oldTree, ctx.decl, t.from, ctx.oldTree.text(t.from) || "");
  const pair = !t.from ? extractedFrom(ctx, t.rel, text) : null;
  if (!pair) return EMPTY;
  const before = factsOf(ctx.oldTree, ctx.decl, pair, ctx.oldTree.text(pair) || "");
  const split = jvmNamer(ctx);
  // 커밋 전 이름은 이름 옮기기를 거쳐 커밋 뒤 이름 공간으로(existed 의 oldSplitOf 와 같음 · 재리뷰 PR #2571 R3-01)
  const mover = moverOf(ctx);
  const splitsOf = (body, move) => R.jvmImports(body).map((i) => split(move(R.jvmNameKey(i))));
  return { ...before, kept: keptBy(splitsOf(afterText(ctx, pair), (n) => n), splitsOf(ctx.oldTree.text(pair) || "", mover)) };
}

/** 이 커밋의 JVM 이름 옮기기 — 처음 부를 때에야 만듦(JVM 이름 바꿈의 옛·새 글을 JVM 이름을 풀 때만 읽음) */
function moverOf(ctx) {
  if (!ctx.moveName) {
    let move = null;
    ctx.moveName = (name) => (move = move || jvmNameMover(ctx))(name);
  }
  return ctx.moveName;
}

/**
 * 바뀐 파일 하나 — 새 위반 후보·기존 수·새 미판정·새 간선 여부
 * 기존 = 규칙 + 대상 파일(이름 바꿈 옮김) 또는 규칙 + JVM import 이름(이름 옮김 · 4a R2-12·R2-13) · 커밋 전 «층이 갈려 미판정»이던 이름도 기존(4a R2-14 ·
 *   Q5-01: «대상 파일을 못 찾음» 미판정은 안 셈) · 새 간선 = 커밋 전에 그 파일도 그 import 이름(패키지로만 찾은 것 포함 · 루트 안팎 없이)도 없던 것(4a R5-01)
 */
function judgeFile(ctx, t) {
  const { newTree, decl, renames } = ctx;
  const text = newTree.text(t.rel) || "";
  const now = factsOf(newTree, decl, t.rel, text);
  const before = beforeOf(ctx, t, text);
  const moved = (p) => renames.get(p) || p;
  const mover = moverOf(ctx);
  const split = jvmNamer(ctx);
  const oldSplitOf = (n) => split(mover(n));
  const name = (n) => oldSplitOf(n).canon;
  const oldKeys = new Set(before.facts.flatMap((f) => [...targetKeys(f.rule, moved(f.target)), ...jvmKeys(f.rule, (f.names || []).map(oldSplitOf))]));
  const oldSplit = new Set(before.analysis.pkgs.filter((p) => p.split).map((p) => name(nameKey(p))));
  const oldNames = new Set([...before.analysis.pkgs.map((p) => name(nameKey(p))), ...before.analysis.edges.flatMap((e) => (e.names || []).map(name))]);
  const oldEdges = new Set(before.analysis.edges.filter(runtimeEdge).map((e) => moved(e.to)));
  // 옛 짝(꺼낸 클래스)에서 물려받는 건 새 이름 단위 — 옛 짝이 커밋 뒤에도 부르는 이름은 제외(before.kept · 리뷰 PR #2560 C-01) · 옛 경로·새 파일이 아니면 전부
  const heirs = (x) => (x.names || []).filter((n) => !before.kept || !before.kept(split(n)));
  const open = (x) => !before.kept || heirs(x).length > 0;
  const known = (e) => open(e) && (oldEdges.has(e.to) || heirs(e).some((n) => oldNames.has(split(n).canon)));
  const newEdges = new Set(now.analysis.edges.filter((e) => runtimeEdge(e) && !known(e)).map((e) => e.to));
  const existed = (f) => open(f) && (targetKeys(f.rule, f.target).some((k) => oldKeys.has(k)) || heirs(f).map(split).some((s) => matchKeys(f.rule, s).some((k) => oldKeys.has(k)) || oldSplit.has(s.canon)));
  const undKey = (u) => u.key || u.spec; // 와일드카드는 끝 .* 를 단 key — spec 은 .* 가 없어 같은 글자의 명시 이름과 겹침(리뷰 R4-03 형제)
  const oldUnd = new Set(before.analysis.undecided.map(undKey));
  const reported = (u) => !oldUnd.has(undKey(u)) || (before.kept && before.kept(split(undKey(u))));
  const fresh = now.facts.filter((f) => !existed(f)).map((f) => ({ ...f, file: t.rel, text }));
  return {
    fresh,
    existing: now.facts.length - fresh.length,
    undecided: now.analysis.undecided.filter(reported),
    newEdges,
    text,
  };
}

/** 고리마다 한 번 — 고리의 새 간선 하나가 이번에 보고되는 위반(예외 판정 뒤)이면 그 고리는 그 위반이 설명함 */
function cyclesOnce(facts, reported, texts) {
  const hit = new Set(reported.map((v) => `${v.file}|${v.target}`));
  const explained = new Set(facts.filter((f) => hit.has(`${f.file}|${f.target}`)).map((f) => f.comp));
  return facts.filter((f) => !explained.has(f.comp)).map((f) => ({ ...f, text: texts.get(f.file) }));
}

/** 위반 후보 → 예외 주석으로 가름 */
function settle(cands, report) {
  for (const f of cands) {
    const { allow, line } = allowAt(f.text, f, { runtimeOnly: !!f.cycle });
    const base = { rule: f.rule, file: f.file, line, target: f.target };
    if (allow && allow.reason) report.allowed.push({ ...base, reason: allow.reason });
    else if (allow) report.violations.push({ ...base, rule: "AR4", message: `이유 없는 예외 주석 — «devkit-arch: allow <이유>» 꼴로(원래 위반 ${f.rule}: ${f.message})` });
    else report.violations.push({ ...base, message: f.message });
  }
}

/**
 * 스테이징 판정 — 레포 안 어느 경로에서 불러도 됨 · opts.since = PR 범위 판정(머지 기준점 대 HEAD · 스테이징 안 봄)
 * @returns {{ exit: 0|1|2, state: "none"|"ok"|"error", errors?: string[], violations: object[], allowed: object[], undecided: object[], existing: number, notices: string[], checked: number }}
 */
function stagedCheck(cwd, opts = {}) {
  try { return judgeStaged(cwd, opts.since); } catch (e) { // 트리가 가리키는 git 객체를 못 읽음 등 — 빈 글로 이어 통과시키지 않고 «확인 못 함»(리뷰 4fe243e059f2)
    // 잡는 건 git 읽기 실패(R.GitReadError)뿐 — 글 읽기가 판정 중에 끼어(newTree.text) 본문을 줄일 수는 없어 종류로 좁힘 · 코드 버그는 원인째 던짐(호출처가 스택과 함께 비정상 종료 · 리뷰 e7959a227edd)
    if (!(e instanceof R.GitReadError)) throw e;
    return { exit: 2, state: "error", errors: [`git 을 못 읽어 확인 못 함: ${String(e.message).split("\n")[0]}`], violations: [], allowed: [], undecided: [], existing: 0, notices: [], checked: 0 };
  }
}

function judgeStaged(cwd, since) {
  const report = { exit: 0, state: "none", violations: [], allowed: [], undecided: [], existing: 0, notices: [], checked: 0 };
  let ctx;
  try { ctx = openContext(cwd, since); } catch (e) {
    if (!(e instanceof R.GitReadError)) throw e;
    return { ...report, exit: 2, state: "error", errors: [`git 레포가 아니거나 git 을 못 읽음: ${String(e.message).split("\n")[0]}`] };
  }
  const parsed = D.parseDecl(ctx.newTree.text(D.DECL_REL));
  if (parsed.state === "error") return { ...report, exit: 1, state: "error", errors: parsed.errors };
  ctx.decl = parsed.state === "ok" ? parsed.decl : null;
  report.state = parsed.state;
  const sources = ctx.touched.filter((t) => R.isSource(t.rel) && ctx.newTree.has(t.rel) && R.isBackend(ctx.newTree, ctx.decl, t.rel));
  const cands = [];
  const texts = new Map();
  const newEdges = new Map();
  for (const t of sources) {
    const j = judgeFile(ctx, t);
    cands.push(...j.fresh);
    report.existing += j.existing;
    report.undecided.push(...j.undecided);
    texts.set(t.rel, j.text);
    if (j.newEdges.size) newEdges.set(t.rel, j.newEdges);
  }
  settle(cands, report);
  if (newEdges.size) settle(cyclesOnce(cycleFacts(ctx, newEdges), report.violations, texts), report);
  report.checked = sources.length;
  report.notices.push(...ctx.notices);
  report.violations.sort((a, b) => a.file.localeCompare(b.file) || a.line - b.line);
  report.exit = report.violations.length ? 1 : 0;
  return report;
}

/** 예외 주석 수 — 한 주석이 층 위반과 그 줄이 닫은 순환을 함께 면제하면 기록은 둘, 주석은 하나(측정 건수 부풀림 방지 · 재리뷰 R-15) */
const allowCommentCount = (r) => new Set((r.allowed || []).map((a) => `${a.file}:${a.line}`)).size;

/** 사람이 읽을 줄들(CLI·커밋 실행기 공용) */
function formatReport(r) {
  const out = [];
  for (const e of r.errors || []) out.push(`✘ ${e}`);
  for (const v of r.violations) out.push(`✘ ${v.file}:${v.line} ${v.rule} — ${v.message}`);
  for (const a of r.allowed) out.push(`· ${a.file}:${a.line} ${a.rule} 예외 — ${a.reason}`);
  for (const u of r.undecided) out.push(`? ${u.file}:${u.line} 미판정 «${u.spec}» — ${u.why}`);
  if (r.existing) out.push(`· 바뀐 파일에 이미 있던 위반 ${r.existing}개 — 막지 않음(줄여 주세요)`);
  for (const n of r.notices) out.push(`⚠ ${n}`);
  return out;
}

module.exports = {
  stagedCheck, formatReport, allowCommentCount, allowAt, judgeLayer, moduleEntryOk, sccOf, freshCycles, allowOf, factsOf, buildGraph, runtimeEdge, jvmNameMover,
  pyImports: R.pyImports, tsImports: R.tsImports, jvmImports: R.jvmImports, blankPy: R.blankPy, blankJs: R.blankJs, blankJvm: R.blankJvm,
};
