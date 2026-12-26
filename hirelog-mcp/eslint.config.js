import tseslint from "typescript-eslint";
import devkit from "../.devkit/lint/eslint-plugin-devkit/index.js";
import common from "../.devkit/lint/eslint/common.json" with { type: "json" };

// React 를 쓰지 않는 서버라 react-hooks 규칙 제외
const rules = Object.fromEntries(
  Object.entries(common.rules).filter(
    ([name]) => !name.startsWith("react-hooks/"),
  ),
);

export default [
  { ignores: ["dist/**"] },
  {
    files: ["**/*.{js,ts,mjs,cjs,mts,cts}"],
    languageOptions: { parser: tseslint.parser },
    plugins: { devkit, "@typescript-eslint": tseslint.plugin },
    settings: { ...common.settings },
    rules,
  },
];
