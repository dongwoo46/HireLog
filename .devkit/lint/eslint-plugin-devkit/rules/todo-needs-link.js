"use strict";
// devkit:test-exempt 규칙 발화 시험은 cases/*.json·lint/semgrep/*.py — bico-app eslint 로 test.js 5규칙 통과 · semgrep --test 4/4(커밋 게이트가 이 시험 꼴을 못 알아봄)
/**
 * todo-needs-link — 추적 고리(이슈 번호 · URL · 날짜 · 티켓 키) 없는 TODO 주석을 보고(CS15).
 * 대상 = 주석 속 낱말 TODO(문장 속 포함) — 경로 «docs/TODO.md 참조» 만 TODO 가 아님(#1574 · #1604 리뷰).
 * 고리는 같은 주석 또는 바로 다음 줄 주석에 있어도 됨(ruff TD003 과 같은 기준).
 * 티켓 키 = 옵션 ticketPrefixes(레포의 키 접두 · 예: ["BICO", "QA"]) — 없으면 대문자-숫자 꼴을 쓰되 UTF-8 · ISO-8601 같은 표준 이름은 제외.
 * FE10 이 허용한 임시 hex 표지(`TODO: 토큰화 …`)는 그 자리의 규칙이 따로 있어 면제(옵션 exempt 로 바꿈 — 주면 그 낱말 포함 여부로).
 */
const LINK = /#\d+|https?:\/\/|\b\d{4}-\d{2}-\d{2}\b/;
const GENERIC_KEY = /\b([A-Z][A-Z0-9]+)-\d+\b/g;
const STANDARD_NAMES = new Set(["UTF", "ISO", "SHA", "MD", "RFC", "ES", "HTTP", "TLS", "SSL", "AES", "RSA", "BASE", "UTC", "GMT", "IPV", "CVE"]);
// TODO = 주석 어디든 낱말 TODO — 문장 속(«연동 TODO.» · «(연동 TODO)» · «TODO B-2:»)도 할 일 표시로 씀(bico-app 실측 · #1604 리뷰).
//   경로 꼴(docs/TODO.md · TODO.md §…)만 할 일이 아님. 머리 태그만 보던 판은 블록 주석·문장 속 TODO 를 조용히 놓쳤음
const TODO_TAG = /\bTODO\b(?!\.\w)/;
// FE10 임시 hex 표지 꼴 — `TODO: 토큰화 필수` · `TODO: 토큰화 — 이유`. «토큰화» 낱말이 어디 있든 면제하면 «토큰화 필요 (TODO)» 같은 진짜 TODO 도 빠짐
const FE10_MARKER = /TODO(?:\([^)]*\))?\s*:?\s*토큰화/;

module.exports = {
  meta: {
    type: "suggestion",
    docs: { description: "TODO 에는 이슈 번호·URL·날짜를 단다 (CS15)" },
    schema: [{
      type: "object",
      properties: { exempt: { type: "array", items: { type: "string" } }, ticketPrefixes: { type: "array", items: { type: "string" } } },
      additionalProperties: false,
    }],
    messages: { untracked: "추적 고리 없는 TODO — 이슈 번호·URL·날짜를 다세요 (CS15)" },
  },
  create(context) {
    const opts = context.options[0] || {};
    const exempt = opts.exempt || null;
    const isExempt = (v) => (exempt ? exempt.some((e) => v.includes(e)) : FE10_MARKER.test(v));
    const prefixes = opts.ticketPrefixes || null;
    const source = context.sourceCode || context.getSourceCode();
    const hasTicket = (text) => {
      if (prefixes) return prefixes.some((p) => new RegExp(`\\b${p.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}-\\d+\\b`).test(text));
      for (const m of text.matchAll(GENERIC_KEY)) if (!STANDARD_NAMES.has(m[1])) return true;
      return false;
    };
    const tracked = (text) => LINK.test(text) || hasTicket(text);
    return {
      Program() {
        const comments = source.getAllComments();
        comments.forEach((c, i) => {
          if (!TODO_TAG.test(c.value)) return;
          if (isExempt(c.value)) return;
          const next = comments[i + 1];
          const nextLine = next && next.loc.start.line === c.loc.end.line + 1 ? next.value : "";
          if (tracked(c.value) || tracked(nextLine)) return;
          context.report({ loc: c.loc, messageId: "untracked" });
        });
      },
    };
  },
};
