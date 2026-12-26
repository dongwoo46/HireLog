"use strict";
/**
 * eslint-plugin-devkit — 팀 규칙 조항(rules/dev-team) 중 코어·공개 플러그인으로 못 막는 것의 커스텀 규칙.
 * 정본은 devkit 한 곳 · 레포에는 lint-sync 가 .devkit/lint/ 로 복사(제안 lint-enforcement-2026-10-13 §2-7).
 * 조항과의 연결 = 조항 enforce 줄의 `eslint:devkit/<규칙>` · 발화 시험 = cases/<규칙>.json(test.js 가 소비 레포의 ESLint 로 돌림).
 */
const rules = {
  "no-swallowed-catch": require("./rules/no-swallowed-catch.js"),
  "effect-cleanup": require("./rules/effect-cleanup.js"),
  "no-server-import-in-client": require("./rules/no-server-import-in-client.js"),
  "todo-needs-link": require("./rules/todo-needs-link.js"),
  "no-inline-hex": require("./rules/no-inline-hex.js"),
  "log-message-literal": require("./rules/log-message-literal.js"),
  "no-status-literal": require("./rules/no-status-literal.js"),
};

module.exports = { meta: { name: "eslint-plugin-devkit" }, rules };
