"use strict";
// devkit:test-exempt 규칙 발화 시험은 cases/log-message-literal.json — 소비 레포 eslint 로 test.js(커밋 게이트가 이 시험 꼴을 못 알아봄)
/**
 * log-message-literal — 로그 메시지는 고정 문자열, 값은 뒤 인자로(AE10 · 제안 lint-js-enforce-gaps-2026-10-21 A).
 * 보고 = 로거 호출의 첫 인자가 값이 든 템플릿 리터럴 · 값과 이은 문자열(+) · 안에 JSON.stringify 호출이 있는 식.
 * 통과 = 문자열 리터럴 · 식 없는 템플릿 · 첫 인자가 아닌 자리의 값.
 * 로거 = 옵션 functions(식별자 정규식) · objects + methods(멤버 호출) — 주면 기본값을 갈아끼움(레포마다 로거 이름이 다름).
 * 기본 = logError·logWarn·logInfo·logDebug · logger.error|warn|info|debug.
 */
const DEFAULTS = { functions: "^log(Error|Warn|Info|Debug)$", objects: ["logger"], methods: "^(error|warn|info|debug)$" };

/** 식 안 어딘가의 JSON.stringify 호출 — 첫 인자 자체가 함수면 멈춤(메시지를 만들어 넘기는 콜백) · 안의 콜백(items.map(i => …))은 내려감(#1722 리뷰). */
// devkit:test-exempt 안의 콜백 stringify · 멤버 옵션 짝은 test.js optionSchemaCases · 발화는 cases/log-message-literal.json(ESLint 9.39.4 · #1722 리뷰)
function hasStringify(node, top = false) {
  if (!node || typeof node !== "object") return false;
  if (node.type === "CallExpression" && node.callee.type === "MemberExpression" && !node.callee.computed &&
    node.callee.object.type === "Identifier" && node.callee.object.name === "JSON" && node.callee.property.name === "stringify") return true;
  if (top && /Function/.test(node.type)) return false;
  for (const k of Object.keys(node)) {
    if (k === "parent" || k === "loc" || k === "range") continue;
    const v = node[k];
    // devkit:test-exempt 발화는 cases/log-message-literal.json(Array.from·replace 콜백 · ESLint 9.39.4)
    // 화살표로 감쌈 — v.some(hasStringify) 는 배열 순번을 top 으로 넘겨 둘째 자리 이후 콜백에서 멈춤(#1722 재리뷰)
    if (Array.isArray(v) ? v.some((x) => hasStringify(x)) : v && typeof v.type === "string" && hasStringify(v)) return true;
  }
  return false;
}

const isStringLiteral = (n) => n.type === "Literal" && typeof n.value === "string";
/** 값과 이은 문자열 — + 의 한쪽이라도 문자열 리터럴·식 없는 템플릿이 아님(둘 다 고정이면 상수). */
function concatWithValue(n) {
  if (n.type !== "BinaryExpression" || n.operator !== "+") return false;
  const fixed = (x) => isStringLiteral(x) || (x.type === "TemplateLiteral" && !x.expressions.length) || (x.type === "BinaryExpression" && x.operator === "+" && !concatWithValue(x));
  return !(fixed(n.left) && fixed(n.right));
}

module.exports = {
  meta: {
    type: "suggestion",
    docs: { description: "로그 메시지는 고정 문자열 — 값은 뒤 인자로 (AE10)" },
    schema: [{
      type: "object",
      properties: { functions: { type: "string" }, objects: { type: "array", items: { type: "string" } }, methods: { type: "string" } },
      // 멤버 호출은 짝으로 — 하나만 주면 다른 쪽이 비어 규칙이 조용히 꺼짐(#1722 리뷰)
      dependencies: { objects: ["methods"], methods: ["objects"] },
      additionalProperties: false,
    }],
    messages: {
      dynamic: "로그 메시지에 값이 섞임 — 메시지는 고정 문자열, 값은 뒤 인자로 (AE10)",
      stringify: "로그 메시지 안에 JSON.stringify — 요청·응답 바디가 기기 로그에 찍힘 · 값은 뒤 인자로, 바디는 남기지 않기 (AE10)",
    },
  },
  create(context) {
    const opts = context.options[0] || {};
    const custom = opts.functions !== undefined || opts.objects !== undefined || opts.methods !== undefined;
    const fnRe = custom ? (opts.functions ? new RegExp(opts.functions) : null) : new RegExp(DEFAULTS.functions);
    const objects = new Set(custom ? opts.objects || [] : DEFAULTS.objects);
    const methodRe = custom ? (opts.methods ? new RegExp(opts.methods) : null) : new RegExp(DEFAULTS.methods);
    const isLogger = (callee) => {
      if (callee.type === "Identifier") return !!fnRe && fnRe.test(callee.name);
      if (callee.type === "MemberExpression" && !callee.computed && callee.object.type === "Identifier")
        return objects.has(callee.object.name) && !!methodRe && methodRe.test(callee.property.name);
      return false;
    };
    return {
      CallExpression(node) {
        if (!isLogger(node.callee) || !node.arguments.length) return;
        const first = node.arguments[0];
        if (hasStringify(first, true)) { context.report({ node: first, messageId: "stringify" }); return; }
        if ((first.type === "TemplateLiteral" && first.expressions.length) || concatWithValue(first)) context.report({ node: first, messageId: "dynamic" });
      },
    };
  },
};
