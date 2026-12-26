"use strict";
/**
 * deps-ready — JS 의존성 설치본이 게이트를 돌릴 상태인지 가리고 설치 명령을 안내(감지와 안내만 · 설치하지 않음).
 *
 * 왜: 새 작업트리에는 설치본이 없고, 메인 설치본을 링크나 상위 폴더 탐색으로 빌려 쓰면 낡은 채로 돎. 그때 린트가
 *   «eslint 설정 읽기 실패»만 내면 코드 결함과 환경 결함을 못 가림(제안 이슈 #3848). 막는 것은 그대로 — 못 잰 것을 통과시키지 않음.
 * 잠금 파일 판정을 따로 둔 까닭: 소비 레포로 복사된 폴더에는 tools/lint-guide.js·mutation-setup.js 가 없고, 그 둘은 모르면 npm 으로 고름 — 여기선 틀린 명령을 권하지 않게 null.
 * 자리: 소비 레포로 복사되는 실행기 폴더 — devkit 도구(feature-init · chore-lane)도 이 파일을 불러 판정을 한 벌로 둠.
 */
const fs = require("fs");
const path = require("path");

/** 잠금 파일 → 설치 명령. 선언과 잠금이 어긋나면 고치지 않고 실패하는 꼴(yarn·bun 은 판마다 선택지가 달라 기본 명령). */
const LOCKS = [
  { files: ["pnpm-lock.yaml"], command: "pnpm install --frozen-lockfile" },
  { files: ["yarn.lock"], command: "yarn install" },
  { files: ["bun.lock", "bun.lockb"], command: "bun install" },
  { files: ["package-lock.json", "npm-shrinkwrap.json"], command: "npm ci" },
];
const UNKNOWN_INSTALL = "의존성 설치";

/** 폴더에서 위로 레포 루트까지(루트 포함). */
function upTo(root, dir) {
  const out = [];
  for (let d = path.resolve(dir); ; d = path.dirname(d)) {
    out.push(d);
    if (d === path.resolve(root) || path.dirname(d) === d) return out;
  }
}

/**
 * 이 폴더의 의존성을 설치하는 명령과 실행할 폴더 — 가장 가까운 잠금 파일 기준.
 * 잠금 파일이 없거나 한 폴더에 두 종류가 있으면 지어내지 않고 command:null.
 * @param {string} root 레포 루트 @param {string} dir @returns {{command:string|null, at:string}}
 */
function installOf(root, dir) {
  const dirs = upTo(root, dir);
  for (const d of dirs) {
    const hits = LOCKS.filter((l) => l.files.some((f) => fs.existsSync(path.join(d, f))));
    if (hits.length) return { command: hits.length === 1 ? hits[0].command : null, at: d };
  }
  return { command: null, at: dirs.find((d) => fs.existsSync(path.join(d, "package.json"))) || path.resolve(root) };
}

/** 모듈 이름에서 패키지 이름 — 상대·절대 경로는 레포 자기 파일이라 null(단 node_modules 안 경로는 그 패키지). */
function packageOf(spec) {
  const s = String(spec || "").replace(/\\/g, "/");
  const inside = s.lastIndexOf("node_modules/");
  const name = inside >= 0 ? s.slice(inside + "node_modules/".length) : s;
  const m = /^(@[^/\s]+\/[^/\s]+|[^./@~\s#:][^/\s:]*)(?:\/|$)/.exec(name); // 첫 글자 ~ · @/ = 레포 안 별칭 경로
  return m ? m[1] : null;
}

/** ESLint·노드가 «그 패키지를 못 찾음»으로 내는 문구들(ESLint 9 실제 출력 대조). */
const MISSING = [
  /Cannot find (?:package|module) ['"]([^'"]+)['"]/,
  /couldn't find the (?:plugin|config) ["']([^"']+)["']/,
  /Failed to load (?:config|plugin) ["']([^"']+)["'] to extend from/,
];

/** 예외 문구에서 못 찾은 패키지 이름 — 설정이 틀린 오류면 null. @param {unknown} err @returns {string|null} */
function missingPackage(err) {
  const text = String((err && err.message) || err || "");
  const m = MISSING.map((re) => re.exec(text)).find(Boolean);
  return m ? packageOf(m[1]) : null;
}

/** real 이 top 체크아웃 자기 것인가 — 메인 안의 .worktrees/ 처럼 사이에 다른 체크아웃(.git)이 끼면 남의 것. */
function ownedBy(top, real) {
  if (real !== top && !real.startsWith(top + path.sep)) return false;
  for (let d = real; d !== top; d = path.dirname(d)) if (fs.existsSync(path.join(d, ".git"))) return false;
  return true;
}

/**
 * 노드가 실제로 읽을 설치본이 이 체크아웃 것이 아니면 그 자리 — 링크 대상이거나 상위 폴더에서 빌린 것 · 제 것이거나 없으면 null.
 * link = 그 링크의 자리(링크일 때만) · broken = 가리키는 곳이 없음.
 * @returns {{path:string, link:string|null, broken:boolean}|null}
 */
function borrowedInstall(root, dir) {
  const top = fs.realpathSync(root);
  for (let d = path.resolve(dir); ; d = path.dirname(d)) {
    const at = path.join(d, "node_modules");
    const st = fs.lstatSync(at, { throwIfNoEntry: false });
    const link = st && st.isSymbolicLink() ? at : null;
    if (link && !fs.existsSync(at)) return { path: path.resolve(d, fs.readlinkSync(at)), link, broken: true };
    if (st) {
      const real = fs.realpathSync(at);
      return ownedBy(top, real) ? null : { path: real, link, broken: false };
    }
    if (path.dirname(d) === d) return null;
  }
}

const runText = (root, install) => {
  const rel = path.relative(path.resolve(root), install.at);
  return `${install.command ? `\`${install.command}\`` : UNKNOWN_INSTALL}${rel ? ` (실행 폴더 ${rel})` : ""}`;
};

/** 빌린 설치본 안내 — 링크면 먼저 지우게 함: 설치 명령이 링크를 따라가 그 너머(남의 설치본)를 비움(npm 11 의 ci 로 확인). */
function borrowedText(from) {
  if (!from) return "";
  const where = ` · 지금 읽는 설치본 위치: ${from.path}(이 작업트리 밖${from.broken ? " · 없는 폴더" : ""})`;
  return from.link ? `${where} · 설치 전에 링크부터 지움: \`rm ${from.link}\`(그대로 설치하면 링크 너머 설치본이 지워짐)` : where;
}

/**
 * 린트가 패키지를 못 찾아 못 돌 때의 안내 한 줄 — 패키지를 못 찾은 오류가 아니면 null(호출부가 원래 문구를 씀).
 * @param {string} root 레포 루트 @param {string} dir ESLint 설정 폴더 @param {unknown} err @returns {string|null}
 */
function missingDepsLine(root, dir, err) {
  const name = missingPackage(err);
  if (!name) return null;
  return `의존성이 설치되지 않았거나 낡음(없는 패키지: ${name}) — 설치: ${runText(root, installOf(root, dir))}${borrowedText(borrowedInstall(root, dir))}`;
}

/** 의존성을 하나라도 선언한 package.json 인가. */
function declaresDeps(dir) {
  try {
    const p = JSON.parse(fs.readFileSync(path.join(dir, "package.json"), "utf8"));
    return ["dependencies", "devDependencies"].some((k) => Object.keys((p && p[k]) || {}).length > 0);
  } catch { return false; }
}

/** 하위 폴더 — 숨김·설치본 제외 · 못 읽으면 빈 목록. */
function childDirs(dir) {
  try { return fs.readdirSync(dir, { withFileTypes: true }).filter((e) => e.isDirectory() && !e.name.startsWith(".") && e.name !== "node_modules").map((e) => path.join(dir, e.name)); }
  catch { return []; }
}

/** 새 작업트리 안내의 줄 상한 — 하위 폴더마다 따로 설치하는 레포에서 출력이 길어지지 않게. */
const MAX_NOTICE = 5;

/**
 * 새 작업트리의 설치본 안내 — 설치를 «실행할 폴더»마다 한 줄(작업공간 레포는 잠금 파일이 있는 루트 한 줄).
 * 루트에 선언이 있으면 루트만, 없으면 두 단계 아래(apps/web 꼴)까지 선언을 찾아 실행할 폴더로 묶음.
 * @param {string} worktree @returns {string[]}
 */
function installNotice(worktree) {
  const kids = declaresDeps(worktree) ? [] : childDirs(worktree);
  const declared = declaresDeps(worktree) ? [worktree] : [...kids, ...kids.flatMap(childDirs)].filter(declaresDeps);
  const places = new Map(declared.map((d) => { const i = installOf(worktree, d); return [i.at, i.command]; }));
  const lines = [...places].filter(([at]) => !fs.existsSync(path.join(at, "node_modules")))
    .map(([at, command]) => `📦 의존성 설치본이 없습니다 — 린트·시험 전에 ${at} 에서 ${command ? `\`${command}\`` : UNKNOWN_INSTALL} 하세요(자동 설치 안 함).`);
  const more = lines.length - MAX_NOTICE;
  return more > 0 ? [...lines.slice(0, MAX_NOTICE), `📦 외 ${more}곳도 설치본이 없습니다.`] : lines;
}

module.exports = { installOf, missingPackage, borrowedInstall, missingDepsLine, installNotice };
