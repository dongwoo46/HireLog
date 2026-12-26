"use strict";
/**
 * devkit https-download — 파일 받기와 sha256 의 공용 자리(ko-sentence-measure 모델 · jvm-fetch JVM 린터).
 * 자리가 lint/runner 인 까닭: 소비 레포 CI 가 실행기 사본(.devkit/lint/runner)만으로 JVM 린터를 받음(tools/ 없음).
 *
 * 넘김(301·302·303·307·308)은 최대 5번 따라감 — GitHub 릴리즈는 다른 호스트로 넘김.
 * 연결 끊김·멈춤은 거절 — 처리 안 된 예외로 죽거나 무한 대기하지 않음(리뷰 #1867).
 * 평문 http 는 루프백(127.0.0.1·localhost·::1)만 — 시험용 가짜 서버 자리 · 넘김 대상에도 같은 판정.
 */
const fs = require("fs");

const IDLE_MS = 60000; // 이만큼 바이트가 안 오면 끊긴 것으로 봄
const LOOPBACK = new Set(["127.0.0.1", "localhost", "[::1]", "::1"]);

/** 받을 수 있는 주소인지 — 아니면 이유 문구. @param {URL} u @returns {string|null} */
function refused(u) {
  if (u.protocol === "https:") return null;
  if (u.protocol === "http:" && LOOPBACK.has(u.hostname)) return null;
  return `https 가 아닌 주소는 받지 않음(${u.protocol}//${u.host}) — 평문 http 는 루프백 시험 서버만`;
}

/**
 * url 을 dest 에 받기(I/O).
 * @param {string} url @param {string} dest
 * @param {{idleMs?:number, agent?:string}} [o] agent = User-Agent 이름
 * @returns {Promise<void>}
 */
function download(url, dest, o = {}, hops = 0) {
  const idleMs = o.idleMs || IDLE_MS;
  return new Promise((resolve, reject) => {
    const u = new URL(url);
    const why = refused(u);
    if (why) { reject(new Error(why)); return; }
    const mod = u.protocol === "https:" ? require("https") : require("http");
    const req = mod.get(u, { headers: { "User-Agent": o.agent || "devkit-https-download" } }, (res) => {
      if ([301, 302, 303, 307, 308].includes(res.statusCode) && res.headers.location && hops < 5) {
        res.resume();
        resolve(download(new URL(res.headers.location, u).toString(), dest, o, hops + 1));
        return;
      }
      if (res.statusCode !== 200) { res.resume(); reject(new Error(`받기 실패 HTTP ${res.statusCode} — ${url}`)); return; }
      // pipeline — 실패하면 쓰기 스트림도 닫음(pipe 는 안 닫아 Windows 에서 지우기가 EBUSY · 리뷰 #1869)
      require("stream").pipeline(res, fs.createWriteStream(dest), (e) => (e ? reject(e) : resolve()));
    });
    req.setTimeout(idleMs, () => req.destroy(new Error(`받기 멈춤(${idleMs / 1000}초 무응답) — 네트워크 확인 · ${url}`)));
    req.on("error", reject);
  });
}

/** 파일 sha256(I/O · 스트림 — 수백 MB 파일도 메모리에 통째로 안 올림). @param {string} file @returns {Promise<string>} */
function sha256Of(file) {
  return new Promise((resolve, reject) => {
    const h = require("crypto").createHash("sha256");
    fs.createReadStream(file).on("error", reject).on("data", (c) => h.update(c)).on("end", () => resolve(h.digest("hex")));
  });
}

module.exports = { download, sha256Of, IDLE_MS };
