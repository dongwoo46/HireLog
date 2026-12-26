"use strict";
/**
 * 인라인 hex 판정 — 스타일·소스 파일의 토큰 소스 밖 따옴표 hex 색(`'#F67900'`)을 찾음(디자인 토큰 규칙 · rules/dev-team/ui-common.md §디자인 시스템·토큰).
 * 자리: lint/runner 안 — lint-sync 가 소비 레포 .devkit/lint/runner 로 복사하고, run.cjs CI 모드(--changed-since)가 PR 이 더한 줄에만 적용.
 *   devkit 쪽 CLI 는 tools/hex-guard.js(이 모듈을 불러 씀 · 판정 SSoT 는 여기).
 * 막는 자리 = CI 하나(사람 결정 2026-11-30 «새 hex 줄만 CI 에서 막음» · 세션 편집 알림 훅은 삭제) — 기존 줄은 안 봄(bico-app 기존 493줄).
 * 정밀도: 토큰 소스(`styles`·`tokens`·`theme` 폴더 · `palette`·`semantic` 이름)·시험·d.ts·생성물 제외 · 따옴표로 감싼 hex 만 ·
 *   «토큰화» 표식 줄과 DOM 선택자 줄은 의도된 예외. 파일 면제 글자는 lint/eslint-plugin-devkit/rules/no-inline-hex.js 와 같아야 함(tests/lint-config.test.js 대조).
 */
const path = require("path");

const SRC_EXT = new Set([".ts", ".tsx", ".js", ".jsx", ".mjs", ".cjs"]);
const EXCLUDE_RX = /(?:^|\/)(?:node_modules|dist|build|\.next|\.expo|coverage|styles|tokens|theme)\//i;
const EXCLUDE_NAME_RX = /(?:palette|semantic)|\.(?:test|spec|stories|d)\.[tj]sx?$|(?:^|\/)__tests__\//i;
// 닫는 따옴표가 자리수를 고정 — alternation 순서 무관
const HEX_RX = /(['"])#[0-9a-fA-F]{3,8}\1/g;
const ALLOW_LINE_RX = /토큰화|querySelector|getElementById/;

/**
 * 스타일·소스 파일인가(토큰 소스·시험·생성물 제외). ignore 를 주면 기본 면제 대신 그 목록만 봄 —
 * 레포 ESLint 설정의 `devkit/no-inline-hex` ignorePaths(규칙이 옵션으로 기본값을 대신하는 것과 같은 뜻 · 리뷰 C-03).
 * @param {string} fp @param {RegExp[]|null} [ignore] @returns {boolean}
 */
function isStyleSourceFile(fp, ignore = null) {
  if (!fp) return false;
  const norm = String(fp).replace(/\\/g, "/");
  if (!SRC_EXT.has(path.extname(norm).toLowerCase())) return false;
  if (ignore) return !ignore.some((re) => re.test(norm));
  if (EXCLUDE_RX.test("/" + norm)) return false;
  if (EXCLUDE_NAME_RX.test(norm)) return false;
  return true;
}

/**
 * 토큰 소스 밖 인라인 hex 위반(순수). lines 가 Set 이면 그 줄 번호만 · null·생략이면 파일 전체 · ignore 는 isStyleSourceFile 와 같음.
 * @param {string} content @param {string} fp @param {Set<number>|null} [lines] @param {RegExp[]|null} [ignore] @returns {Array<{line:number, text:string}>}
 */
function findInlineHex(content, fp, lines = null, ignore = null) {
  if (!isStyleSourceFile(fp, ignore) || typeof content !== "string") return [];
  const out = [];
  const all = content.split(/\r?\n/);
  for (let i = 0; i < all.length; i++) {
    if (lines && !lines.has(i + 1)) continue;
    const ln = all[i];
    if (ALLOW_LINE_RX.test(ln)) continue;
    HEX_RX.lastIndex = 0;
    let m;
    while ((m = HEX_RX.exec(ln)) !== null) out.push({ line: i + 1, text: m[0] });
  }
  return out;
}

const FIX_HINT = "디자인 토큰으로 바꾸세요(grep -rn \"<HEX>\" src/styles/ 로 토큰 찾기 · 없으면 사람 확인 뒤 신설 · 임시면 같은 줄에 «// TODO: 토큰화 필수»)";

module.exports = { isStyleSourceFile, findInlineHex, FIX_HINT, EXCLUDE_RX, EXCLUDE_NAME_RX };
