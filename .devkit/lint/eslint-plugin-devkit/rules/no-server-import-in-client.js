"use strict";
/**
 * no-server-import-in-client — 'use client' 파일이 서버 전용 모듈을 import·재수출하면 보고(NX6).
 * 서버 전용 판정 = 옵션 serverModules 의 정규식(레포가 자기 경로를 더함). 기본값은 관례 이름만.
 * 타입 전용 import·export 는 실행 시 지워져 번들에 안 들어가므로 면제 — `import { type AppRouter } from "~/server/api/root"`(create-t3-app 관용구 · #1574 리뷰).
 */
const DEFAULT_SERVER = ["^server-only$", "^next/headers$", "(^|/)server(/|$)", "\\.server(\\.[cm]?[jt]sx?)?$"];

module.exports = {
  meta: {
    type: "problem",
    docs: { description: "클라이언트 컴포넌트는 서버 전용 모듈을 import 하지 않는다 (NX6)" },
    schema: [{ type: "object", properties: { serverModules: { type: "array", items: { type: "string" } } }, additionalProperties: false }],
    messages: { serverImport: "'use client' 파일이 서버 전용 모듈 «{{source}}» 을 import 합니다 (NX6)" },
  },
  create(context) {
    const patterns = (((context.options[0] || {}).serverModules) || DEFAULT_SERVER).map((p) => new RegExp(p));
    let isClient = false;
    const check = (node, kind, specKinds) => {
      if (!isClient || !node.source) return;
      if (kind === "type" || (specKinds.length && specKinds.every((k) => k === "type"))) return;
      const source = String(node.source.value);
      if (patterns.some((re) => re.test(source))) context.report({ node, messageId: "serverImport", data: { source } });
    };
    return {
      Program(node) {
        isClient = node.body.some((s) => s.type === "ExpressionStatement" && s.directive === "use client");
      },
      ImportDeclaration(node) { check(node, node.importKind, node.specifiers.map((s) => s.importKind)); },
      // 재수출도 번들에 서버 모듈을 끌어옴 — `export { db } from "@/server/db"`
      ExportNamedDeclaration(node) { check(node, node.exportKind, node.specifiers.map((s) => s.exportKind)); },
      ExportAllDeclaration(node) { check(node, node.exportKind, []); },
    };
  },
};
