"use strict";
// devkit:test-exempt 규칙 발화 시험은 cases/*.json — bico-app eslint 로 test.js 5규칙 통과(swallowed 15·10 · todo 12·9)(커밋 게이트가 이 시험 꼴을 못 알아봄)
// devkit:test-exempt 2026-10-20 안내 문구(docs·message)만 새 AE21 로 — 판정 로직 불변, 발화 시험 cases/*.json 그대로 · 리뷰 2회차 R2-01 «보이게 처리» 갈래 추가도 문구만 · R3-01 «로그와 함께» 문구만
/**
 * no-swallowed-catch — 잡은 예외를 다시 던지지도, 로그를 남기지도, 다음 처리기로 넘기지도 않으면 보고(CS14 · AE21).
 * 대상 둘 — catch 블록 · promise 의 .catch(콜백). 안쪽 함수(콜백) 안의 throw·로그는 그 catch 의 처리가 아님.
 * 빈 catch 블록은 코어 no-empty 몫 — 단 주석만 있는 블록은 no-empty 가 통과시켜 여기서 잡음(주석은 처리가 아님 · #1574 리뷰).
 * 다음 처리기로 넘기기(reject · rejectWithValue · next)는 AE21 이 인정하는 처리.
 * 로그 수준은 info 도 인정 — 클라이언트의 예상된 실패는 info 기록(사람 결정 · logInfo 와 logger.info 같은 기준).
 */
const DEFAULT_LOGGERS = ["logError", "logWarn", "logInfo", "reportError", "captureException"];
const LOG_METHODS = new Set(["error", "warn", "info", "exception", "fatal"]);
const FORWARDERS = new Set(["reject", "rejectWithValue", "next"]);
const FUNCTION_TYPES = new Set(["FunctionExpression", "ArrowFunctionExpression", "FunctionDeclaration"]);

/** 노드 아래(안쪽 함수 제외)를 훑어 조건을 만족하는 노드가 있나. */
function some(node, pred) {
  if (!node || typeof node.type !== "string") return false;
  if (pred(node)) return true;
  for (const key of Object.keys(node)) {
    if (key === "parent") continue;
    const v = node[key];
    const kids = Array.isArray(v) ? v : [v];
    for (const k of kids) {
      if (k && typeof k.type === "string" && !FUNCTION_TYPES.has(k.type) && some(k, pred)) return true;
    }
  }
  return false;
}

module.exports = {
  meta: {
    type: "problem",
    docs: { description: "catch 는 다시 던지거나 다음 처리기로 넘긴다 — 타입을 못 가리면 경계 지점에서만 기록하고 가둔다 (CS14 · AE21)" },
    schema: [{ type: "object", properties: { loggers: { type: "array", items: { type: "string" } } }, additionalProperties: false }],
    messages: { swallowed: "잡은 예외를 삼킵니다 — 다시 던지거나 다음 처리기로 넘기거나, 로그와 함께 실패를 알리는 값으로 돌려주세요. 경계 지점(이벤트 처리기·error boundary)이면 기록하고 사용자에게 보이세요. 로그만 붙이고 대체값으로 잇지 마세요 (CS14 · AE21)" },
  },
  create(context) {
    const loggers = new Set(((context.options[0] || {}).loggers) || DEFAULT_LOGGERS);
    const source = context.sourceCode || context.getSourceCode();
    const handles = (n) => {
      if (n.type === "ThrowStatement") return true;
      if (n.type !== "CallExpression") return false;
      const c = n.callee;
      const name = c.type === "Identifier" ? c.name : c.type === "MemberExpression" && c.property.type === "Identifier" ? c.property.name : null;
      if (!name) return false;
      if (loggers.has(name)) return true;
      // 넘기기는 «무엇을» 넘겨야 처리 — `next()`(오류 없이 진행) · `it.next()`(반복자)는 아님(#1604 리뷰)
      // `Promise.reject(e)` 는 다시 던지기(AE21 이 처리로 인정)
      if (FORWARDERS.has(name)) return n.arguments.length > 0 && (name === "rejectWithValue" || c.type === "Identifier"
        || (name === "reject" && c.type === "MemberExpression" && c.object.type === "Identifier" && c.object.name === "Promise"));
      return c.type === "MemberExpression" && LOG_METHODS.has(name);
    };
    return {
      CatchClause(node) {
        if (!node.body.body.length && !source.getCommentsInside(node.body).length) return; // 진짜 빈 블록 = no-empty
        if (!some(node.body, handles)) context.report({ node, messageId: "swallowed" });
      },
      // promise.catch(콜백) — `.catch(() => null)` · `.catch(() => {})` 처럼 처리 없이 끝나는 콜백
      CallExpression(node) {
        const c = node.callee;
        if (c.type !== "MemberExpression" || c.property.type !== "Identifier" || c.property.name !== "catch") return;
        const fn = node.arguments[0];
        if (!fn || !FUNCTION_TYPES.has(fn.type)) return; // .catch(handleError) 처럼 이름 넘기기는 그 함수 몫
        // 진짜 빈 화살표 콜백 `.catch(() => {})` 은 AE21 의 no-restricted-syntax 선택자 몫(중복 경고 방지) — 선택자는 화살표만 봐서 function 식은 여기서
        if (fn.type === "ArrowFunctionExpression" && fn.body.type === "BlockStatement" && !fn.body.body.length && !source.getCommentsInside(fn.body).length) return;
        // 식 본문 빈 꼴(null · undefined · void 0)도 같은 선택자 몫(AE21 · #1722 리뷰)
        // devkit:test-exempt 건너뜀은 cases/no-swallowed-catch.json 통과 사례 둘(ESLint 9.39.4)
        const b = fn.type === "ArrowFunctionExpression" ? fn.body : null;
        if (b && ((b.type === "Literal" && b.raw === "null") || (b.type === "Identifier" && b.name === "undefined") || (b.type === "UnaryExpression" && b.operator === "void" && b.argument.type === "Literal"))) return;
        if (!some(fn.body, handles)) context.report({ node: fn, messageId: "swallowed" });
      },
    };
  },
};
