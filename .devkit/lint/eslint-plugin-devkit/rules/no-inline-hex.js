"use strict";
/**
 * no-inline-hex — 색 hex(#RGB · #RGBA · #RRGGBB · #RRGGBBAA)를 코드에 쓰면 보고(FE9). 문자열 안의 hex 도 봄('1px solid #e5e7eb').
 * 면제 — FE10 의 임시 표지(같은 줄 주석에 «토큰화» · hex-guard 와 같은 낱말) · DOM 선택자 인자(querySelector('#fab')) ·
 *   숫자만 4자리('#1234' — 이슈·PR 번호) · 첫 hex 가 그 번호인 문자열의 뒤 숫자만 hex · 객체 속성 값이 아니고 CSS 표지 없는 문장 속 일반 낱말 뒤의
 *   숫자만 3자리('Room #123' — 회색 꼴 '#000' '#999' 는 보고 · 'underline #123' 같은 3자리 색은 글자로 못 갈라 놓침, 사람 결정 2026-10-19) · hex 가 진실의 원천인 파일(토큰·테마·스타일 폴더 · 팔레트 · 시험 · 생성물).
 * 파일 면제 목록은 tools/hex-guard.js 의 EXCLUDE_RX · EXCLUDE_NAME_RX 와 같아야 함 — 이 플러그인은 소비 레포로 복사돼 require 못 해서
 *   글자를 옮겨 두고 devkit 시험(tests/lint-config.test.js)이 두 목록을 대조(#1574 리뷰 · bico-app 경고 1088건 중 596건이 이 파일들).
 */
const HEX = "#(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{4}|[0-9a-fA-F]{3})(?![0-9A-Za-z_-])";
const WHOLE = new RegExp(`^${HEX}$`);
const INSIDE = new RegExp(`(?:^|[\\s,(:])(${HEX})`, "g");
// 이슈·PR 번호 꼴 — 0 으로 시작하는 '#0008'(RN 반투명 검정)은 색이라 면제 안 함(#1604 리뷰)
const DIGITS_ONLY_SHORT = /^#[1-9]\d{3}$/;
// 문장 속 숫자만 3자리 hex 가 일반 낱말 뒤('Room #123' · '수정 (#332)')면 번호 — 앞의 공백·번호·문장 괄호는 건너뜀.
// 색으로 보는 경우 — 객체 속성 값(RN 스타일 · 'underline #123') · 문자열에 CSS 표지(속성: 값 · ; · 숫자+단위)가 있음 ·
// CSS 값 낱말 뒤('thin #333') · 숫자·기호 뒤('0 0 0 #000') · 회색 꼴(0 시작 · 한 숫자 반복 — '#000' '#999'). 낱말 목록만으론 못 가름(#1633 재리뷰)
const DIGITS_ONLY = /^#\d+$/;
// 낱말 뒤 번호 면제는 3자리만 — 6자리는 'underline #212529' · 'Navy (#123456)' 처럼 색이 많고 낱말 목록으론 못 가름(#1633 재리뷰)
const SHORT_NUMBER = /^#\d{3}$/;
const GRAY_LIKE = /^#(?:0\d\d|(\d)\1\1)$/;
const CSS_MARK = /[a-z-]{1,30}\s*:\s*[^;,]{0,200}[#\d]|;|\d(?:px|em|rem|vw|vh|%)(?![A-Za-z])/i;
// 쉼표는 번호 바로 뒤만 · 여는 괄호는 공백 뒤(문장 괄호)만 — 'var(--text, #212529)' · 'gradient(to right, #…' 는 색.
// 갈래 첫 글자가 겹치지 않게 — 겹치면 공백 덩어리에서 지수 역추적(#1633 3차 리뷰 · 공백 24개 20초)
const NUMBER_TAIL = /(?:\s|(?<=\s)\(|#\d+\)?,?)+$/;
const WORD_BEFORE = /([A-Za-z가-힣]+)\.?$/;
const CSS_WORDS = /^(?:px|em|rem|vw|vh|vmin|vmax|pt|dp|ch|ex|solid|dashed|dotted|double|groove|ridge|inset|outset|thin|medium|thick|none|transparent|gradient|color|background|border|fill|stroke|shadow|outline)$/i;
const CSS_COMMENT = /\/\*[\s\S]*?\*\//g;
const DOM_METHODS = new Set(["querySelector", "querySelectorAll", "closest", "matches", "getElementById"]);
const MARKER = "토큰화";
const DEFAULT_IGNORE_DIRS = "(?:^|\\/)(?:node_modules|dist|build|\\.next|\\.expo|coverage|styles|tokens|theme)\\/";
const DEFAULT_IGNORE_NAMES = "(?:palette|semantic)|\\.(?:test|spec|stories|d)\\.[tj]sx?$|(?:^|\\/)__tests__\\/";

module.exports = {
  DEFAULT_IGNORE_DIRS, DEFAULT_IGNORE_NAMES, NUMBER_TAIL, CSS_MARK, WORD_BEFORE,
  meta: {
    type: "suggestion",
    docs: { description: "색은 디자인 토큰으로 — 인라인 hex 금지 (FE9)" },
    schema: [{ type: "object", properties: { ignorePaths: { type: "array", items: { type: "string" } } }, additionalProperties: false }],
    messages: { hex: "인라인 hex «{{value}}» — 디자인 토큰을 쓰세요. 임시면 같은 줄에 «// TODO: 토큰화 필수» (FE9 · FE10)" },
  },
  create(context) {
    // 파일 면제는 레포 안 상대 경로로 — 절대 경로면 체크아웃 자리(/build/src · /home/runner/work/theme)가 레포 전체를 면제(#1604 리뷰)
    const abs = String(context.filename || (context.getFilename && context.getFilename()) || "");
    const cwd = String(context.cwd || (context.getCwd && context.getCwd()) || "");
    const rel = cwd && require("path").isAbsolute(abs) && !require("path").relative(cwd, abs).startsWith("..") ? require("path").relative(cwd, abs) : abs;
    const filename = rel.replace(/\\/g, "/");
    const ignore = ((context.options[0] || {}).ignorePaths || [DEFAULT_IGNORE_DIRS, DEFAULT_IGNORE_NAMES]).map((p) => new RegExp(p, "i"));
    if (filename && ignore.some((re) => re.test(filename))) return {};
    const source = context.sourceCode || context.getSourceCode();
    const marked = (node) => source.getAllComments().some((c) => c.loc.start.line === node.loc.start.line && c.value.includes(MARKER));
    const check = (node, value) => {
      // 문자열 속 CSS 주석(/* QA #324 */)은 색이 아님 — 걷고 봄
      const text = String(value).replace(CSS_COMMENT, " ").trim();
      // CSS 표지는 숫자만 후보가 나올 때만 잼(긴 리터럴마다 미리 돌지 않게 · #1633 재리뷰)
      let cssText;
      const css = () => (cssText === undefined ? (cssText = CSS_MARK.test(text)) : cssText);
      // 앞 64자만 — 긴 글자 덩어리에서 정규식이 이차 시간으로 도는 것 방지(#1633 재리뷰)
      const afterWord = (m) => {
        const end = m.index + m[0].length - m[1].length;
        const w = WORD_BEFORE.exec(text.slice(Math.max(0, end - 64), end).replace(NUMBER_TAIL, ""));
        return Boolean(w) && !CSS_WORDS.test(w[1]);
      };
      // 첫 hex 가 4자리 번호('#1234')인 문자열은 번호 목록 — 이어지는 숫자만 hex 도 번호('Fixes #1234; also #567' · 기준이 통째로 건너뛰던 조건과 같음)
      let sawIssue = false;
      let first = true;
      const p = node.parent;
      const styleValue = Boolean(p) && p.type === "Property" && p.value === node;
      const isNumber = (h, m) => DIGITS_ONLY.test(h) && (sawIssue || (!styleValue && SHORT_NUMBER.test(h) && !GRAY_LIKE.test(h) && !css() && afterWord(m)));
      const isColor = (m) => {
        const wasFirst = first;
        first = false;
        if (DIGITS_ONLY_SHORT.test(m[1])) { if (wasFirst) sawIssue = true; return false; }
        return !isNumber(m[1], m);
      };
      let hit = null;
      if (WHOLE.test(text)) { if (!DIGITS_ONLY_SHORT.test(text)) hit = text; }
      else for (const m of text.matchAll(INSIDE)) if (isColor(m)) { hit = m[1]; break; }
      if (!hit) return;
      if (p && p.type === "CallExpression" && p.callee.type === "MemberExpression" && p.callee.property.type === "Identifier"
        && DOM_METHODS.has(p.callee.property.name)) return;
      if (marked(node)) return;
      context.report({ node, messageId: "hex", data: { value: hit } });
    };
    return {
      Literal(node) { if (typeof node.value === "string") check(node, node.value); },
      TemplateLiteral(node) { for (const q of node.quasis) check(node, q.value.cooked); },
    };
  },
};
