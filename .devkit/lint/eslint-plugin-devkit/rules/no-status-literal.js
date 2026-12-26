"use strict";
// devkit:test-exempt 발화 시험은 cases/no-status-literal.json(소비 레포 eslint 로 test.js 가 돌림) + tests/rule-reach-status-literal.test.js 의 가짜 컨텍스트 시험
/**
 * no-status-literal — 상태값을 문자열 리터럴로 비교·대입하면 보고(CS24).
 * 대상 = `x.status === 'PAID'` · `'PAID' == status` · `x.status !== 'X'` · `x.status = 'FAILED'` (속성 이름 status 또는 변수 status).
 * 통과 = 상수·열거형 값(`x.status === OrderStatus.PAID`) · 숫자(`res.status === 200`) · 다른 속성(`statusMessage`) · 비교가 아닌 연산.
 * 면제 파일 = 시험 · 마이그레이션 · 시드 · 픽스처 · 열거형·상수 정의 파일 — 문자열이 정의이거나 기대값인 자리.
 * 한계 — `switch (x.status) { case 'PAID' }` · 객체 리터럴 `{ status: 'PAID' }` · 변수에 담은 비교는 못 봄(오탐을 줄이려 비교·대입 두 꼴만).
 * 외부 API 응답 값 비교도 걸림 — 외부 값도 상수로 두기를 권하고, 어려우면 사유 표식(eslint-disable 사유 주석).
 * 수준은 warn — 기존 줄을 한꺼번에 막지 않고 고치는 줄에서만 바꾸는 규칙(CS24 · 일괄 교체 없음).
 * Python 판 = lint/semgrep/status-literal-comparison(바뀐 줄만 막음 · devkit-scope: changed-lines).
 */
const EXEMPT_PATH = [
  /(?:^|\/)(?:__tests__|__mocks__|tests?|specs?|migrations?|seeds?|fixtures?|constants?|enums?)\//i,
  /\.(?:test|spec|stories)\.[tj]sx?$/i,
  /(?:^|[-./])(?:status(?:es)?|enums?|constants?)\.[tj]s$/i,
];
const COMPARE = new Set(["==", "===", "!=", "!=="]);

const isStatusRef = (n) => !!n && (
  (n.type === "Identifier" && n.name === "status") ||
  (n.type === "MemberExpression" && !n.computed && n.property && n.property.type === "Identifier" && n.property.name === "status"));
const isStringLiteral = (n) => !!n && (
  (n.type === "Literal" && typeof n.value === "string") ||
  (n.type === "TemplateLiteral" && (n.expressions || []).length === 0));

module.exports = {
  EXEMPT_PATH,
  meta: {
    type: "suggestion",
    docs: { description: "상태값은 열거형·상수로 비교·대입한다 (CS24)" },
    schema: [],
    messages: { literal: "상태값을 문자열로 비교·대입하지 마세요 — 열거형·상수를 쓰고 없는 값은 거기에 더하세요 (CS24)" },
  },
  create(context) {
    const abs = String(context.filename || (context.getFilename && context.getFilename()) || "").replace(/\\/g, "/");
    // 레포(cwd) 상대경로로 판정 — 절대경로면 레포가 test·specs 폴더 아래 클론될 때 전부 면제(PR 리뷰 R1-7 · rule-pointer 의 같은 부류 수정 선례)
    const cwd = String(context.cwd || (context.getCwd && context.getCwd()) || "").replace(/\\/g, "/").replace(/\/$/, "");
    const file = cwd && abs.startsWith(`${cwd}/`) ? abs.slice(cwd.length + 1) : abs;
    if (EXEMPT_PATH.some((re) => re.test(file))) return {};
    const check = (node, a, b) => {
      if ((isStatusRef(a) && isStringLiteral(b)) || (isStatusRef(b) && isStringLiteral(a))) context.report({ node, messageId: "literal" });
    };
    return {
      BinaryExpression(node) { if (COMPARE.has(node.operator)) check(node, node.left, node.right); },
      AssignmentExpression(node) { if (node.operator === "=" && isStatusRef(node.left) && isStringLiteral(node.right)) context.report({ node, messageId: "literal" }); },
    };
  },
};
