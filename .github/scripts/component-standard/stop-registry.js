#!/usr/bin/env node
// vendored from devkit v1.14.0 tools/stop-registry.js
"use strict";
/**
 * Stop 등록 펼치기 — hooks.json 의 Stop 은 묶음 실행기 한 칸, 실제 훅 목록은 hooks/stop-bundle.json.
 * «Stop 에 무엇이 걸렸나» 를 읽는 도구·시험은 이 함수로 펼친 뷰를 본다(옛 hooks.json 과 같은 항목 모양).
 *
 * 모은 까닭: 실행기가 등록을 한 칸으로 줄여 hooks.json 만 읽던 검사 10여 곳이 Stop 훅 18개를 못 보게 됨.
 * 읽는 법을 한 곳에 두면 목록 파일의 이름·순서·timeout·onFailure 가 옛 등록과 같은 모양으로 나옴.
 */
const fs = require("fs");
const path = require("path");

const RUNNER = "stop-bundle.js";

/**
 * hooks 설정(JSON)의 Stop 을 펼친 사본 — 실행기 항목은 목록의 훅 항목들로 바뀌고 입력은 그대로 둠.
 * keepRunner 면 실행기 항목도 남김 — 등록 대조 검사는 실행기 자신의 onFailure·timeout 도 봐야 함.
 * @param {object} cfg hooks.json 내용 @param {{list?:{name:string,timeout:number,onFailure?:string}[], root?:string, keepRunner?:boolean}} [o]
 * @returns {object}
 */
function expandStop(cfg, o) {
  const opts = o || {};
  const out = JSON.parse(JSON.stringify(cfg || {}));
  const stop = out.hooks && out.hooks.Stop;
  if (!Array.isArray(stop)) return out;
  const hasRunner = stop.some((g) => (g.hooks || []).some((h) => String(h.command || "").includes(`/hooks/${RUNNER}`)));
  if (!hasRunner) return out; // 실행기가 없는 설정(소비 레포·시험 픽스처)은 읽을 목록이 없으니 그대로
  let list = opts.list;
  if (!list) {
    const p = path.join(opts.root || path.join(__dirname, ".."), "hooks", "stop-bundle.json");
    const j = JSON.parse(fs.readFileSync(p, "utf8"));
    list = Array.isArray(j) ? j : j.hooks;
  }
  out.hooks.Stop = stop.map((g) => ({
    ...g,
    hooks: (g.hooks || []).flatMap((h) => {
      if (!String(h.command || "").includes(`/hooks/${RUNNER}`)) return [h];
      const kids = list.map((c) => {
        const e = { type: "command", command: String(h.command).replace(RUNNER, `${c.name}.js`), timeout: c.timeout };
        if (c.onFailure) e.onFailure = c.onFailure;
        return e;
      });
      return opts.keepRunner ? [h, ...kids] : kids;
    }),
  }));
  return out;
}

/** hooks.json 을 읽어 Stop 을 펼친 설정 — 기본 = 이 레포의 hooks/hooks.json. @param {string} [file] */
function readHooksExpanded(file) {
  const p = file || path.join(__dirname, "..", "hooks", "hooks.json");
  return expandStop(JSON.parse(fs.readFileSync(p, "utf8")), { root: path.dirname(path.dirname(p)) });
}

module.exports = { expandStop, readHooksExpanded, RUNNER };
