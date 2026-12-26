"use strict";
/**
 * devkit arch 선언 판정부 — `rules/architecture.json` 의 형식 검사와 파일 → 층 분류(순수 · I/O 없음).
 *
 * 왜 lint/arch 아래 자립 모듈: 커밋 판정(staged.cjs)이 lint-sync 로 소비 레포 `.devkit/lint/arch/` 에 복사돼
 *   devkit 없는 동료의 커밋 훅에서도 실행(설계 계획 결정 7) — devkit tools/ 모듈 require 금지.
 *   tools/arch-check.js(validate·suggest)도 이 파일을 씀 — 판정 지도 한 벌.
 * 형식 = 설계서 docs/features/done/code-architecture-checks/development-plan.md §4.1
 */
const path = require("path");

/** 선언 파일 상대 경로(레포 루트 기준) */
const DECL_REL = "rules/architecture.json";
const STYLES = ["clean", "layered", "hybrid"];
const MODULE_STYLES = ["clean", "layered"];
/** 언어 → 소스 확장자 · 선언의 language 는 이 키 중 하나 */
const LANGS = {
  python: [".py"],
  typescript: [".ts", ".tsx", ".js", ".jsx", ".mjs", ".cjs", ".mts", ".cts"],
  java: [".java"],
  kotlin: [".kt"],
};

/** glob → 정규식 — `**` = 여러 단계(빈 것 포함) · `*` = 한 단계 안 · `?` = 한 글자. 경로는 `/` 구분 */
function globRe(g) {
  const esc = String(g).replace(/[.+^${}()|[\]\\]/g, "\\$&");
  const body = esc
    .replace(/\*\*\//g, "\u0001")
    .replace(/\*\*/g, "\u0000")
    .replace(/\*/g, "[^/]*")
    .replace(/\?/g, "[^/]")
    .replace(/\u0001/g, "(?:.*/)?")
    .replace(/\u0000/g, ".*");
  return new RegExp(`^${body}$`);
}
const reCache = new Map();
const globTest = (g, f) => {
  if (!reCache.has(g)) reCache.set(g, globRe(g));
  return reCache.get(g).test(f);
};

const isStrArr = (v) => Array.isArray(v) && v.length > 0 && v.every((x) => typeof x === "string" && x.trim() !== "");
const isObj = (v) => !!v && typeof v === "object" && !Array.isArray(v);

/** 응용 층으로 보는 층 이름(대소문자 무시) — suggest 초안 이름 application 과 흔한 별칭 · hybrid 모듈 기본 입구 자리(계획 결정 5b) */
const APP_LAYER_NAMES = ["application", "app", "service", "services", "usecase", "usecases", "use_case", "use_cases", "app_services"];
/** 층 지도의 응용 층 { name, globs } | null */
const appLayerOf = (spec) => ((spec && Array.isArray(spec.layers)) ? spec.layers : []).find((l) => isObj(l) && typeof l.name === "string" && APP_LAYER_NAMES.includes(l.name.toLowerCase())) || null;

/** 자리마다 허용 키 — 오타(forbidenExternal·allowskip)를 조용히 무시하면 그 규칙이 꺼진 채 통과(1단계 리뷰 P-05) */
const KEYS = {
  decl: ["version", "roots"],
  root: ["path", "language", "package", "style"],
  layered: ["layers", "shared", "allowSkip", "forbiddenExternal", "ports"],
  clean: ["layers", "shared", "forbiddenExternal", "ports"],
  hybrid: ["defaultStyle", "modules", "layered", "clean"],
  module: ["name", "globs", "style", "entry"],
  layer: ["name", "globs"],
};
const unknownKeys = (obj, allowed, where) => Object.keys(obj).filter((k) => !allowed.includes(k)).map((k) => `${where}: 모르는 키 «${k}»(허용: ${allowed.join("·")})`);

/** 루트 경로 비교용 정규화 — `app`·`app/`·`./app` 를 같은 경로로(1단계 리뷰 P-04) */
const normRoot = (p) => path.posix.normalize(String(p).replace(/\\/g, "/")).replace(/\/+$/, "") || ".";

/** 층 목록 하나의 검사 — [{ name, globs[] }] · 이름 중복 금지 @returns {string[]} 오류 */
function checkLayers(layers, where) {
  const errs = [];
  if (!Array.isArray(layers) || layers.length === 0) return [`${where}.layers: 층이 하나 이상 있어야 합니다`];
  const seen = new Set();
  layers.forEach((l, i) => {
    const at = `${where}.layers[${i}]`;
    if (!isObj(l)) { errs.push(`${at}: { name, globs } 꼴이어야 합니다`); return; }
    errs.push(...unknownKeys(l, KEYS.layer, at));
    if (typeof l.name !== "string" || !l.name.trim()) errs.push(`${at}.name: 비었습니다`);
    else if (seen.has(l.name)) errs.push(`${at}.name: «${l.name}» 가 겹칩니다`);
    else seen.add(l.name);
    if (!isStrArr(l.globs)) errs.push(`${at}.globs: 문자열 glob 이 하나 이상 있어야 합니다`);
  });
  return errs;
}

/** forbiddenExternal: { <층 이름>: [패키지…] } — 키는 선언한 층 이름 */
function checkForbidden(fe, layerNames, where) {
  if (fe === undefined) return [];
  if (!isObj(fe)) return [`${where}.forbiddenExternal: { 층: [패키지] } 꼴이어야 합니다`];
  const errs = [];
  for (const [k, v] of Object.entries(fe)) {
    if (!layerNames.includes(k)) errs.push(`${where}.forbiddenExternal: «${k}» 는 선언한 층이 아닙니다`);
    if (!isStrArr(v)) errs.push(`${where}.forbiddenExternal.${k}: 패키지 이름이 하나 이상 있어야 합니다`);
  }
  return errs;
}

/** clean·layered 한 벌(층 지도)의 검사 — 루트 바로 아래(extraKeys = 루트 키) 또는 hybrid 의 layered·clean 칸 */
function checkSpec(spec, style, where, extraKeys = []) {
  const errs = unknownKeys(spec, [...extraKeys, ...KEYS[style]], where);
  errs.push(...checkLayers(spec.layers, where));
  const names = Array.isArray(spec.layers) ? spec.layers.filter(isObj).map((l) => l.name) : [];
  if (spec.shared !== undefined && !isStrArr(spec.shared)) errs.push(`${where}.shared: 문자열 glob 목록이어야 합니다`);
  errs.push(...checkForbidden(spec.forbiddenExternal, names, where));
  if (style === "layered") {
    if (spec.allowSkip !== undefined && typeof spec.allowSkip !== "boolean") errs.push(`${where}.allowSkip: true 또는 false 여야 합니다`);
    if (spec.ports !== undefined) errs.push(`${where}.ports: 포트 자리는 clean 에만 둡니다`);
  }
  if (style === "clean" && spec.ports !== undefined && !isStrArr(spec.ports)) errs.push(`${where}.ports: 문자열 glob 목록이어야 합니다`);
  return errs;
}

/** entry 없는 hybrid 모듈인데 그 구조 지도에 응용 층 이름이 없음 — 기본 입구를 정할 수 없어 형식 오류(조용한 기본값 금지 · 리뷰 P-01) */
function entryless(r, def, at) {
  return r.modules.flatMap((m, j) => {
    if (!isObj(m) || m.entry !== undefined) return [];
    const st = m.style === undefined ? def : m.style;
    if (!isObj(r[st]) || !Array.isArray(r[st].layers) || appLayerOf(r[st])) return [];
    return [`${at}.modules[${j}]: «${m.name}» 는 entry 가 없고 ${st} 층 지도에 응용 층(이름 ${APP_LAYER_NAMES.slice(0, 4).join("·")} 등)이 없어 공개 입구를 정할 수 없습니다 — entry 를 선언하세요`];
  });
}

/** 루트 경로 겹침·중첩 — 한 파일이 두 루트에 속하면 어느 지도로 잴지 정해지지 않음 */
function checkRootPaths(roots) {
  const errs = [];
  const seen = [];
  roots.forEach((r, i) => {
    if (!isObj(r) || typeof r.path !== "string" || !r.path.trim()) return;
    const p = normRoot(r.path);
    for (const q of seen) {
      if (q.p === p) errs.push(`roots[${i}].path: «${r.path}» 가 roots[${q.i}] «${q.raw}» 와 겹칩니다`);
      else if (q.p === "." || p === "." || p.startsWith(q.p + "/") || q.p.startsWith(p + "/")) errs.push(`roots[${i}].path: «${r.path}» 와 roots[${q.i}] «${q.raw}» 가 서로 안에 있습니다(중첩 루트)`);
    }
    seen.push({ p, i, raw: r.path });
  });
  return errs;
}

/**
 * 선언 전체의 형식 검사(파일 시스템 안 봄)
 * @param {any} decl @returns {string[]} 오류 — 빈 배열이면 형식 정상
 */
function validateShape(decl) {
  if (!isObj(decl)) return ["선언은 JSON 객체여야 합니다"];
  const errs = [];
  if (decl.version !== 1) errs.push("version: 1 이어야 합니다");
  errs.push(...unknownKeys(decl, KEYS.decl, "선언"));
  if (!Array.isArray(decl.roots) || decl.roots.length === 0) return [...errs, "roots: 루트가 하나 이상 있어야 합니다"];
  decl.roots.forEach((r, i) => {
    const at = `roots[${i}]`;
    if (!isObj(r)) { errs.push(`${at}: 객체여야 합니다`); return; }
    if (typeof r.path !== "string" || !r.path.trim()) errs.push(`${at}.path: 비었습니다`);
    else if (path.isAbsolute(r.path) || r.path.split(/[\\/]/).includes("..")) errs.push(`${at}.path: 레포 안 상대 경로여야 합니다(절대 경로·.. 금지)`);
    if (!Object.prototype.hasOwnProperty.call(LANGS, r.language)) errs.push(`${at}.language: ${Object.keys(LANGS).join("·")} 중 하나여야 합니다`);
    if (r.package !== undefined && (typeof r.package !== "string" || !r.package.trim())) errs.push(`${at}.package: 문자열이어야 합니다`);
    if (!STYLES.includes(r.style)) { errs.push(`${at}.style: ${STYLES.join("·")} 중 하나여야 합니다(선언 안 함은 파일을 두지 않음)`); return; }
    if (r.style !== "hybrid") { errs.push(...checkSpec(r, r.style, at, KEYS.root)); return; }
    errs.push(...unknownKeys(r, [...KEYS.root, ...KEYS.hybrid], at));
    // hybrid — 모듈마다 clean·layered, 없으면 defaultStyle(기본 layered)
    const def = r.defaultStyle === undefined ? "layered" : r.defaultStyle;
    if (!MODULE_STYLES.includes(def)) errs.push(`${at}.defaultStyle: clean 또는 layered 여야 합니다`);
    if (!Array.isArray(r.modules) || r.modules.length === 0) { errs.push(`${at}.modules: 모듈이 하나 이상 있어야 합니다`); return; }
    const used = new Set([def]);
    const mods = new Set();
    r.modules.forEach((m, j) => {
      const mat = `${at}.modules[${j}]`;
      if (!isObj(m)) { errs.push(`${mat}: 객체여야 합니다`); return; }
      errs.push(...unknownKeys(m, KEYS.module, mat));
      if (typeof m.name !== "string" || !m.name.trim()) errs.push(`${mat}.name: 비었습니다`);
      else if (mods.has(m.name)) errs.push(`${mat}.name: «${m.name}» 가 겹칩니다`);
      else mods.add(m.name);
      if (!isStrArr(m.globs)) errs.push(`${mat}.globs: 문자열 glob 이 하나 이상 있어야 합니다`);
      if (m.style !== undefined && !MODULE_STYLES.includes(m.style)) errs.push(`${mat}.style: clean 또는 layered 여야 합니다`);
      if (m.entry !== undefined && !isStrArr(m.entry)) errs.push(`${mat}.entry: 문자열 glob 목록이어야 합니다`);
      used.add(m.style === undefined ? def : m.style);
    });
    for (const st of used) {
      if (!MODULE_STYLES.includes(st)) continue;
      if (!isObj(r[st])) errs.push(`${at}.${st}: 모듈이 ${st} 를 쓰므로 ${st} 층 지도가 있어야 합니다`);
      else errs.push(...checkSpec(r[st], st, `${at}.${st}`));
    }
    errs.push(...entryless(r, def, at));
  });
  errs.push(...checkRootPaths(decl.roots));
  return errs;
}

/**
 * 선언 글 → 판정 결과(순수)
 * @param {string|null} text null = 파일 없음(선언 안 함)
 * @returns {{ state: "none" } | { state: "error", errors: string[] } | { state: "ok", decl: object }}
 */
function parseDecl(text) {
  if (text === null || text === undefined) return { state: "none" };
  let decl;
  try { decl = JSON.parse(text); } catch (e) { return { state: "error", errors: [`${DECL_REL} JSON 오류: ${e.message}`] }; }
  const errors = validateShape(decl);
  return errors.length ? { state: "error", errors } : { state: "ok", decl };
}

const posixRel = (rel) => String(rel).split(path.sep).join("/");

/** 이 파일(루트 기준 상대 경로)이 걸리는 층 이름 목록 · shared 는 "(shared)" — shared 와 층에 함께 걸리면 둘 다 돌려 겹침으로 드러냄(1단계 리뷰 P-03) */
function classify(rel, spec) {
  const f = posixRel(rel);
  const hits = (spec.layers || []).filter((l) => (l.globs || []).some((g) => globTest(g, f))).map((l) => l.name);
  if (Array.isArray(spec.shared) && spec.shared.some((g) => globTest(g, f))) hits.unshift("(shared)");
  return hits;
}

/** 루트의 층 지도 묶음 — clean·layered 는 하나, hybrid 는 쓰인 구조마다 */
function specsOf(root) {
  if (root.style !== "hybrid") return [{ style: root.style, spec: root }];
  return MODULE_STYLES.filter((st) => isObj(root[st])).map((st) => ({ style: st, spec: root[st] }));
}

/**
 * 파일 하나를 잴 지도 — hybrid 는 파일이 속한 모듈의 구조(없으면 defaultStyle) 하나만(두 지도에 다 대보던 1단계 리뷰 P-02)
 * @returns {{ style: string, spec: object|null, modules: string[] }} modules = 걸린 모듈 이름(둘 이상이면 모듈 겹침)
 */
function fileSpec(rel, root) {
  if (root.style !== "hybrid") return { style: root.style, spec: root, modules: [] };
  const f = posixRel(rel);
  const hit = (root.modules || []).filter((m) => isObj(m) && (m.globs || []).some((g) => globTest(g, f)));
  const style = (hit[0] && hit[0].style) || root.defaultStyle || "layered";
  return { style, spec: isObj(root[style]) ? root[style] : null, modules: hit.map((m) => m.name) };
}

/** 레포 상대 경로가 속한 루트와 루트 안 상대 경로 · 없으면 null(루트는 겹치지 않음 — validateShape 보장) */
function rootOf(repoRel, decl) {
  const f = posixRel(repoRel);
  for (const root of (decl && decl.roots) || []) {
    const p = normRoot(root.path);
    if (p === ".") return { root, rel: f };
    if (f.startsWith(p + "/")) return { root, rel: f.slice(p.length + 1) };
  }
  return null;
}

module.exports = { DECL_REL, STYLES, MODULE_STYLES, LANGS, KEYS, APP_LAYER_NAMES, appLayerOf, globRe, globTest, isObj, isStrArr, normRoot, validateShape, parseDecl, classify, specsOf, fileSpec, rootOf };
