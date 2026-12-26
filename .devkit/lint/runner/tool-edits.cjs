"use strict";
/**
 * 도구가 넣은 경로 치환 기록 — doc-rename --yes 가 링크만 고친 파일마다 «고치기 전·뒤 내용 해시와 바꾼 경로 쌍»을 레포 밖에 남기고,
 * 파일 전체 의무 게이트(api-errors · 린트 실행기 · vendor-doc-gate)가 «바꾸기 전 → 바꾼 뒤»가 기록된 치환만으로 이어지는 파일을 판정에서 뺌.
 *
 * 왜: 규칙 이사(bico-app PR #562)의 주석 경로 치환 108파일이 «건드린 파일»로 잡혀 사람 승인 우회 3번과 --no-verify 1번이 필요했음.
 *   파일 전체 의무의 근거(사람 결정 2026-09-28)는 «그 파일에서 일할 때 고친다»인데 도구 치환은 그 전제 밖(제안 2026-11-19-tool-path-rewrite-whole-file-gates).
 * 판정은 둘 다 맞아야 함 — 1. 내용 해시 대조: 사람이 한 줄이라도 더 고치면 바꾼 뒤 해시가 기록에 없어 다시 걸림 · 기록을 못 읽으면 빼지 않음(fail-closed)
 *   2. 글 대조: 바뀐 줄마다 기록된 경로 쌍을 가리키는 문서 경로 토큰만 다름(줄 수·토큰 밖 글자 그대로). 기록은 레포 밖 평문이라 한 줄 써 넣으면 1 은 통과하므로,
 *   2 가 없으면 아무 코드 편집이나 «도구 치환»으로 빠짐(리뷰 C-01 · 삼킨 예외 추가가 AE21 을 탈출구 기록 없이 통과).
 * 치환을 다시 적용해 비교하지 않음 — doc-rename 치환은 문맥 규칙(링크 자리·같은 이름 판정)이라 글자 치환으로 재현 불가. 2 는 «경로 토큰끼리만 바뀌었나»만 봄.
 * 이 파일은 린트 실행기와 함께 소비 레포로 복사되므로(lint-sync) node 기본 모듈만 씀 · devkit 도구도 이 파일을 불러 판정이 한 곳에만 있음.
 */
const fs = require("fs");
const os = require("os");
const path = require("path");
const crypto = require("crypto");

const sha = (text) => crypto.createHash("sha256").update(String(text), "utf8").digest("hex");

/** 레포 하나의 기록 파일 — 작업트리 최상위의 실제 경로로 가름(worktree 마다 따로 · 커밋한 곳에서 다시 읽음). */
function storePath(root) {
  const real = fs.realpathSync(root);
  return path.join(os.homedir(), ".devkit", "tool-edits", `${sha(real).slice(0, 16)}.jsonl`);
}

/**
 * 링크만 고친 파일들을 기록. 실패는 던짐 — 부르는 쪽이 알리고, 게이트는 기록이 없으니 빼지 않음(느슨해지지 않음).
 * @param {string} root @param {{file:string, before:string, after:string}[]} edits 내용 원문 @param {string[]} pair [옛 경로, 새 경로]
 * @returns {number} 기록한 줄 수
 */
function record(root, edits, pair, tool) {
  const lines = edits.filter((e) => e.before !== e.after).map((e) => JSON.stringify({ at: new Date().toISOString(), tool: tool || "doc-rename", file: e.file, before: sha(e.before), after: sha(e.after), pair }));
  if (!lines.length) return 0;
  const p = storePath(root);
  fs.mkdirSync(path.dirname(p), { recursive: true });
  fs.writeFileSync(p, [...recent(p), ...lines].join("\n") + "\n"); // 오래된 줄은 쓸 때 버림 — 판정이 매 커밋 통째로 읽음(리뷰 C-03)
  return lines.length;
}

const KEEP_DAYS = 30; // 이름 바꾸기와 그 커밋 사이 — 넘으면 기록이 없어 지금처럼 판정할 뿐(느슨해지지 않음)

/** 남길 기존 줄 — 못 읽으면 빈 목록(새로 씀). 날짜를 못 읽는 줄도 버림. */
function recent(p) {
  let raw = "";
  try { raw = fs.readFileSync(p, "utf8"); } catch (_) { return []; }
  const cut = Date.now() - KEEP_DAYS * 86400000;
  return raw.split("\n").filter((l) => { try { return Date.parse(JSON.parse(l).at) >= cut; } catch (_) { return false; } });
}

/** 기록 읽기 — 못 읽으면 null(판정 불가). 깨진 줄은 건너뜀(그 줄만큼 덜 빼는 쪽). */
function load(root) {
  let raw;
  try { raw = fs.readFileSync(storePath(root), "utf8"); } catch (_) { return null; }
  const out = [];
  const cut = Date.now() - KEEP_DAYS * 86400000; // 정리 전이라도 오래된 줄은 판정에 안 씀(QA N-02)
  for (const l of raw.split("\n")) { if (!l) continue; try { const j = JSON.parse(l); if (j && typeof j.file === "string" && typeof j.before === "string" && typeof j.after === "string" && Date.parse(j.at) >= cut) out.push(j); } catch (_) { /* 깨진 줄 */ } }
  return out;
}

// 경로 토큰 — doc-rename 이 고치는 경로 글자(tools/doc-rename.js SEG 에 «/» 를 더함). 조각(#)·질의(?)는 토큰 밖이라 그대로여야 함.
const TOKEN = /[\w가-힣@.\-/]+/g;
const segsOf = (p) => String(p).split("/").filter(Boolean);
// 경로 뒤에 붙은 조사·문장 부호(«DEEPLINK.md는» · «docs/a.md.») — doc-rename 은 경로 뒤 한글·마침표를 경계로 봄
const TRAIL = /[가-힣.]+$/;

/** 경로 토큰 해석 — 앞머리는 «/» 하나나 «./»·«../» 묶음만, 마디는 비지 않고 «.»·«..» 아님(«e//x.md» 같은 주석 끼워 넣기 거부). */
function parsePath(tok) {
  const m = /^(\/|(?:\.\.?\/)*)(.*)$/.exec(tok);
  const rest = m[2];
  const folder = rest.endsWith("/");
  const parts = (folder ? rest.slice(0, -1) : rest).split("/");
  if (parts.some((x) => !x || x === "." || x === "..")) return null;
  return { parts, folder, rooted: m[1] === "/" };
}

const isTail = (h, full) => h.length > 0 && h.length <= full.length && h.every((x, i) => x === full[full.length - h.length + i]);

/**
 * 옛 토큰 x 가 새 토큰 y 로 «기록된 경로 치환» 꼴인가 — x = (옛 경로 꼬리 마디) + R, y = (새 경로 꼬리 마디) + R, R 은 같음.
 * 사슬이면 쌍 여럿 중 옛 쪽·새 쪽 아무거나. 꼴만으로는 위조 쌍(cfg.md→off.md)을 못 가르므로, 쌍이 실제 이동인지는 judge 가 트리로 대조함(리뷰 3회차 C-01).
 * 그래서 꼴은 doc-rename 이 만드는 것을 다 받음 — 맨 폴더 언급(«rules/가이드 참고») · 옮긴 폴더 속 비문서 파일(리뷰 R3-01).
 */
function swapOf(x, y, pairs) {
  const a = parsePath(x), b = parsePath(y);
  if (!a || !b || a.folder !== b.folder || a.rooted !== b.rooted) return false; // 앞머리 «/» 를 붙이거나 떼는 건 doc-rename 치환이 아님(QA B-02 정규식 리터럴 열기)
  const olds = pairs.map((p) => segsOf(p[0])), news = pairs.map((p) => segsOf(p[1]));
  const max = Math.min(a.parts.length, b.parts.length) - 1;
  for (let r = 0; r <= max; r++) {
    const ra = a.parts.slice(a.parts.length - r), rb = b.parts.slice(b.parts.length - r);
    if (ra.join("/") !== rb.join("/")) break;
    const ha = a.parts.slice(0, a.parts.length - r), hb = b.parts.slice(0, b.parts.length - r);
    if (olds.some((o) => isTail(ha, o)) && news.some((n) => isTail(hb, n))) return true;
  }
  return false;
}

/** 두 토큰 — 그대로, 아니면 같은 꼬리(조사·마침표)를 뗀 뒤 swapOf. */
function swapped(t, u, pairs) {
  if (swapOf(t, u, pairs)) return true;
  const pt = (t.match(TRAIL) || [""])[0], pu = (u.match(TRAIL) || [""])[0];
  return pt !== "" && pt === pu && swapOf(t.slice(0, -pt.length), u.slice(0, -pu.length), pairs);
}

/** 한 줄 — 토큰 밖 글자가 같고, 다른 토큰은 모두 기록된 경로 치환. */
function lineSwapOnly(a, b, pairs) {
  const sa = a.split(TOKEN), sb = b.split(TOKEN);
  const ta = a.match(TOKEN) || [], tb = b.match(TOKEN) || [];
  if (sa.length !== sb.length || ta.length !== tb.length || sa.some((x, i) => x !== sb[i])) return false;
  return ta.every((t, i) => t === tb[i] || swapped(t, tb[i], pairs));
}

/**
 * 앞뒤 글이 «기록된 경로 치환»으로만 다른가(순수) — 줄 수가 같고 바뀐 줄마다 lineSwapOnly.
 * @param {string} beforeText @param {string} afterText @param {string[][]} pairs 그 파일 기록의 [옛, 새] 쌍들(사슬이면 여럿)
 */
function pathSwapOnly(beforeText, afterText, pairs) {
  const ok = (pairs || []).filter((p) => Array.isArray(p) && p.length === 2 && segsOf(p[0]).length && segsOf(p[1]).length);
  if (!ok.length) return false;
  const a = String(beforeText).split("\n"), b = String(afterText).split("\n");
  if (a.length !== b.length) return false;
  return a.every((line, i) => line === b[i] || lineSwapOnly(line, b[i], ok));
}

/**
 * 판정기 — 한 번 읽은 기록으로 여러 파일을 판정. 기록을 못 읽으면 늘 false.
 * `has(file)` 로 기록 없는 파일은 내용을 읽기 전에 거를 수 있음(리뷰 C-03 · 커밋마다 파일당 git 두 번).
 * @param {string} root @returns {((file:string, beforeText:string|null, afterText:string|null) => boolean) & {has:(file:string)=>boolean}}
 */
function judge(root) {
  let entries = null;
  try { entries = load(root); } catch (_) { entries = null; }
  const byFile = new Map();
  for (const e of entries || []) { if (!byFile.has(e.file)) byFile.set(e.file, []); byFile.get(e.file).push(e); }
  const fn = (file, beforeText, afterText, trees) => {
    if (!trees || typeof trees.before !== "function" || typeof trees.after !== "function" || beforeText == null || afterText == null || beforeText === afterText) return false; // 트리 대조 못 함 = 안 뺌
    const edges = byFile.get(file);
    if (!edges) return false;
    // 같은 파일을 여러 번 고쳤으면 기록이 사슬로 이어짐 — 바꾸기 전 해시에서 바꾼 뒤 해시까지 기록만 따라 닿는가
    const goal = sha(afterText);
    const seen = new Set([sha(beforeText)]);
    const queue = [...seen];
    const used = [];
    let reached = false;
    while (queue.length && !reached) {
      const cur = queue.shift();
      for (const e of edges) {
        if (e.before !== cur || seen.has(e.after)) continue;
        used.push(e.pair);
        if (e.after === goal) { reached = true; break; }
        seen.add(e.after); queue.push(e.after);
      }
    }
    const folded = reached ? foldMoves(used.filter(Array.isArray), trees) : null;
    // 토큰 대조는 접은 쌍만 — 진짜 사슬의 최종 diff 엔 중간 마디가 안 남음(QA 5회차 R5-01 · 중간 마디끼리 바꾸기)
    return !!folded && pathSwapOnly(beforeText, afterText, folded);
  };
  fn.has = (file) => byFile.has(file);
  return fn;
}

/**
 * 쌍이 이 변경 안의 실제 이동인가 — 사슬(a→b→c)은 시작점→끝점 순이동 하나로 접어, 시작점은 바꾸기 전 트리에만 있고 끝점은 바꾼 뒤 트리에 있으며 지나간 경로는 바꾼 뒤 트리에 없어야 함.
 * 기록은 레포 밖 평문이라 쌍을 위조할 수 있지만, 트리 이동은 같은 커밋·PR diff 에 드러나므로 꼴 대조만으로 못 막는 위조를 여기서 막음(리뷰 3회차 C-01 · QA B-02).
 * 순환·자기 쌍·갈래는 거부 — 쌍끼리 서로를 중간 경로로 메워 트리 이동 없이 통과하던 구멍(QA 4회차 B-03).
 * 끝점은 바꾸기 전 트리에 없던 새 경로, 마디 «.»·«..»·빈 경로 거부 — 상관없는 삭제 + 끝점 «.» 로 이동 없이 통과하던 구멍(QA 5회차 R5-01).
 * 확인기가 던지면 안 뺌. @param {string[][]} pairs @param {{before:(p:string)=>boolean, after:(p:string)=>boolean}} trees
 */
function movedInTree(pairs, trees) {
  return foldMoves(pairs, trees) !== null;
}

/** 실제 이동이면 사슬마다 접은 [시작점, 끝점] 쌍 목록, 아니면 null(판정 근거는 movedInTree 주석). */
function foldMoves(pairs, trees) {
  if (!pairs.length) return null;
  const key = (p) => { const s = segsOf(p); return s.length && s.every((x) => x !== "." && x !== "..") ? s.join("/") : null; };
  const next = new Map(), prev = new Map(), raw = new Map();
  for (const [from, to] of pairs) {
    const f = key(from), t = key(to);
    if (!f || !t || f === t || (next.has(f) && next.get(f) !== t) || (prev.has(t) && prev.get(t) !== f)) return null;
    next.set(f, t); prev.set(t, f);
    if (!raw.has(f)) raw.set(f, from);
    if (!raw.has(t)) raw.set(t, to);
  }
  const ends = chainEnds(next, prev);
  if (!ends || !trees.moves || typeof trees.moves.renamed !== "function" || typeof trees.moves.modified !== "function") return null; // git 이 본 이동을 못 읽음 = 안 뺌
  // 트리만으로는 «이동»과 «상관없는 삭제 + 추가»·교차 쌍을 못 가름 — 끝점이 새 경로면 git 이름 바꾸기(-M)여야 함(28cc4991dc54)
  //   끝점이 전에도 있었으면 doc-rename --merge 합치기 — 원본은 지워지고 끝점은 이 변경에서 수정됐어야 함(bb20aae2d41f)
  const gitMoved = (origin, end) => (trees.before(end) ? trees.moves.modified(end) : trees.moves.renamed(origin, end));
  try {
    const real = ends.every(({ origin, path, end }) => trees.before(origin) && path.every((p) => !trees.after(p)) && trees.after(end) && gitMoved(origin, end));
    return real ? ends.map(({ origin, end }) => [raw.get(origin), raw.get(end)]) : null;
  } catch (_) { return null; }
}

/** 사슬마다 시작점·지나간 경로(시작점 포함, 끝점 제외)·끝점 — 시작점이 없는 고리(순환)가 있으면 null. */
function chainEnds(next, prev) {
  const out = [];
  let covered = 0;
  for (const origin of next.keys()) {
    if (prev.has(origin)) continue;
    const path = [origin];
    let cur = next.get(origin);
    while (next.has(cur)) { path.push(cur); cur = next.get(cur); }
    covered += path.length;
    out.push({ origin, path, end: cur });
  }
  return covered === next.size ? out : null;
}

const { execFileSync } = require("child_process");
/**
 * 트리 안 경로 확인기(파일·폴더) — rev 가 비면 스테이지(인덱스), 아니면 그 커밋(HEAD 가 없는 첫 커밋은 git 이 던짐 → 안 뺌). 결과는 경로마다 캐시. git 실패는 «없음»이 아니라 던짐(movedInTree 가 안 뺌).
 * @param {string} root @param {string} [rev]
 */
function treeExists(root, rev) {
  const cache = new Map();
  return (p) => {
    const rel = segsOf(p).join("/");
    if (!rel) return false;
    if (!cache.has(rel)) {
      // 기록 경로는 레포 밖 평문 — pathspec 매직(:!x)·글롭이 «있음»을 만들던 구멍(QA 4회차 R4-03)
      const args = rev ? ["ls-tree", "--name-only", rev, "--", rel] : ["ls-files", "--cached", "--", rel];
      const out = execFileSync("git", ["--literal-pathspecs", "-C", root, ...args], { encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] });
      cache.set(rel, out.trim() !== "");
    }
    return cache.get(rel);
  };
}

/**
 * git 이 본 이름 바꾸기·수정 목록 → 확인기(순수). 폴더 쌍은 그 안 파일이 같은 꼬리로 옮겨진 이름 바꾸기가 하나라도 있으면 이동.
 * @param {string[][]} renames [옛, 새] 파일 경로 @param {string[]} modified 수정된 파일 경로
 */
function movesOf(renames, modified) {
  const mod = new Set(modified.map((p) => segsOf(p).join("/")));
  return {
    renamed(from, to) {
      const f = segsOf(from).join("/"), t = segsOf(to).join("/");
      return !!f && !!t && renames.some(([o, n]) => (o === f && n === t) || (o.startsWith(`${f}/`) && n.startsWith(`${t}/`) && o.slice(f.length) === n.slice(t.length)));
    },
    modified: (p) => mod.has(segsOf(p).join("/")),
  };
}

/**
 * 바꾸기 전 rev → 뒤(afterRev, 비면 스테이지) 사이 git 이 본 이름 바꾸기(-M · 내용 유사도 기본 50%)와 수정. 첫 질의 때 한 번 읽음 · git 실패는 던짐(foldMoves 가 안 뺌).
 * @param {string} root @param {string} rev @param {string} [afterRev]
 */
function treeMoves(root, rev, afterRev) {
  let data = null;
  const load = () => {
    if (data) return data;
    const args = afterRev ? ["diff", "--name-status", "-M", "-z", rev, afterRev] : ["diff", "--cached", "--name-status", "-M", "-z", rev];
    const parts = execFileSync("git", ["-C", root, ...args], { encoding: "utf8", stdio: ["ignore", "pipe", "pipe"], maxBuffer: 64 * 1024 * 1024 }).split("\0");
    const renames = [], modified = [];
    for (let i = 0; i < parts.length && parts[i];) {
      const st = parts[i];
      if (st[0] === "R" || st[0] === "C") { if (st[0] === "R") renames.push([parts[i + 1], parts[i + 2]]); i += 3; continue; }
      if (st[0] === "M") modified.push(parts[i + 1]);
      i += 2;
    }
    data = movesOf(renames, modified);
    return data;
  };
  return { renamed: (f, t) => load().renamed(f, t), modified: (p) => load().modified(p) };
}

/**
 * 세 게이트가 함께 쓰는 나누기 — 기록 없는 항목은 내용을 안 읽고 남김. 판정 모듈·기록을 못 읽으면 전부 남김.
 * @template T @param {string} root @param {T[]} items
 * @param {{file:(it:T)=>string, before:(it:T)=>string|null, after:(it:T)=>string|null, trees:{before:(p:string)=>boolean, after:(p:string)=>boolean}, eligible?:(it:T)=>boolean}} get trees = 바꾸기 전·뒤 트리의 경로 확인기(treeExists)
 * @returns {{kept:T[], rewrites:T[]}}
 */
function partition(root, items, get) {
  const j = judge(root);
  const kept = [], rewrites = [];
  for (const it of items) {
    const f = get.file(it);
    if ((!get.eligible || get.eligible(it)) && j.has(f) && j(f, get.before(it), get.after(it), get.trees)) rewrites.push(it);
    else kept.push(it);
  }
  return { kept, rewrites };
}

/** 한 파일만 판정할 때. */
function rewriteOnly(root, file, beforeText, afterText, trees) {
  return judge(root)(file, beforeText, afterText, trees);
}

const EXCLUDED = "tool-path-rewrite";

module.exports = { storePath, record, load, judge, partition, pathSwapOnly, movedInTree, treeExists, treeMoves, movesOf, rewriteOnly, sha, EXCLUDED };
