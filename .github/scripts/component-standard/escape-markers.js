// vendored from devkit v1.14.0 tools/escape-markers.js
"use strict";
/**
 * 게이트 우회 표식 목록 — 사람이 명령·세션 하나에 붙이는 탈출구 이름(hook-io.escapeDeclared · process.env 직접 읽기).
 * 시험 자식으로 새면 시험이 띄운 게이트가 열려 판정이 갈림(46db6f30c518 · release.js 직행 뒤 check 의존시험 빨강 2회 재현).
 * 시험 러너(test-run · test-tmp · test-suite-audit)가 자식 env 에서 이 이름만 지움 — DEVKIT_HOME·DEVKIT_SINK_DIR 같은 시험 격리 값은 표식이 아니라 남김(사람 결정 2026-11-22).
 * 목록이 SSoT — hook-io.escapeDeclared 는 여기 없는 이름을 받으면 던짐(새 표식을 안 적으면 그 게이트 시험이 바로 빨강) · process.env 를 직접 읽는 표식은 tests/escape-markers.test.js 가 우회 꼴 이름 상수 전부와 대조.
 */
const ESCAPE_MARKERS = Object.freeze([
  "DEVKIT_ALLOW_API_ERRORS",
  "DEVKIT_ALLOW_CD_GIT",
  "DEVKIT_ALLOW_DIRTY_HEAD",
  "DEVKIT_ALLOW_FOREIGN_REPO_WRITE",
  "DEVKIT_ALLOW_NO_CONSUMER_CHECK",
  "DEVKIT_ALLOW_NO_DONE_ASK",
  "DEVKIT_ALLOW_NO_GATE_CORPUS",
  "DEVKIT_ALLOW_NO_INTENT",
  "DEVKIT_ALLOW_NO_LINT_PR",
  "DEVKIT_ALLOW_NO_PR_SECTIONS",
  "DEVKIT_ALLOW_NO_QA",
  "DEVKIT_ALLOW_NO_QUERY_REUSE",
  "DEVKIT_ALLOW_NO_REUSE_CHECK",
  "DEVKIT_ALLOW_NO_TEST_PLAN",
  "DEVKIT_ALLOW_PROTECTED_COMMIT",
  "DEVKIT_ALLOW_PROTECTED_HEAD",
  "DEVKIT_ALLOW_PR_BASE",
  "DEVKIT_ALLOW_PR_CLAIM",
  "DEVKIT_ALLOW_PR_HEAD",
  "DEVKIT_ALLOW_STALE_FLOWS",
  "DEVKIT_ALLOW_STALE_PR",
  "DEVKIT_ALLOW_TOUCHED_FILE",
  "DEVKIT_ALLOW_UNDECIDABLE_GATE",
  "DEVKIT_ALLOW_UNMERGED_PROPOSAL",
  "DEVKIT_ALLOW_VENDOR_DOC",
  "DEVKIT_CONCURRENCY_BUDGET_SKIP",
  "DEVKIT_LOADTEST_ENV_OK",
  "DEVKIT_MERGE_BATCH_PENDING_OK",
  "DEVKIT_MERGE_HUMAN_ORDER_OK",
  "DEVKIT_MERGE_OPEN_BLOCKER_OK",
  "DEVKIT_MERGE_STALE_BASE_OK",
  "DEVKIT_NO_VERIFY_OK",
  "DEVKIT_PLACEMENT_SKIP",
  "DEVKIT_PROPOSAL_SKIP",
  "DEVKIT_SESSION_SCOPE_OK",
  "DEVKIT_SHARED_DOC_GATE",
  "DEVKIT_SKILL_DIRECT",
  "DEVKIT_STATIC_CHECKS_SKIP",
  "DEVKIT_TEST_OUTPUT_OK",
  "DEVKIT_TEST_PATH_OK",
  "DEVKIT_TEST_SLOT_OK",
  "DEVKIT_WORKTREE_EXEMPT",
  "DEVKIT_WORK_SIZING_SKIP",
]);

/** env 사본에서 우회 표식만 뺌(원본은 안 바꿈). 순수. @param {object} env @returns {object} */
function withoutEscapeMarkers(env) {
  const out = { ...env };
  for (const k of ESCAPE_MARKERS) delete out[k];
  return out;
}

module.exports = { ESCAPE_MARKERS, withoutEscapeMarkers };
