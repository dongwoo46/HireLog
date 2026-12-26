import assert from "node:assert/strict";
import { spawn, type ChildProcess } from "node:child_process";
import { once } from "node:events";
import { after, before, test } from "node:test";

const PORT = 18787;
const ENDPOINT = `http://127.0.0.1:${PORT}/mcp`;
const DAILY_PORT = PORT + 1;
const servers: ChildProcess[] = [];

function start(port: number, limits: Record<string, string>) {
  const server = spawn(process.execPath, ["--import", "tsx", "src/http.ts"], {
    env: {
      ...process.env,
      PORT: String(port),
      HOST: "127.0.0.1",
      // 닿지 않는 주소: 실제 API 로 나가지 않게 함
      HIRELOG_API_BASE_URL: "http://127.0.0.1:1",
      HIRELOG_MCP_SERVICE_KEY: "test-key",
      ...limits
    },
    stdio: ["ignore", "pipe", "ignore"]
  });
  servers.push(server);
  return server;
}

before(async () => {
  await Promise.all([
    once(start(PORT, { MCP_WRITE_RATE_LIMIT_PER_MIN: "1" }).stdout!, "data"),
    once(start(DAILY_PORT, { MCP_WRITE_LIMIT_PER_DAY: "1" }).stdout!, "data")
  ]);
});

after(() => {
  servers.forEach((server) => server.kill());
});

function post(body: unknown, endpoint = ENDPOINT, contentType = "application/json") {
  return fetch(endpoint, {
    method: "POST",
    headers: {
      "Content-Type": contentType,
      Accept: "application/json, text/event-stream"
    },
    body: JSON.stringify(body)
  });
}

function toolCall(name: string, args: Record<string, unknown> = {}) {
  return { jsonrpc: "2.0", id: 1, method: "tools/call", params: { name, arguments: args } };
}

const register = toolCall("jd_register", {
  brandName: "a",
  brandPositionName: "b",
  url: "http://localhost/job"
});

test("인증 헤더 없이 도구를 부를 수 있다", async () => {
  const response = await post(toolCall("ping"));

  assert.equal(response.status, 200);
});

test("묶음 요청은 등록 제한을 피할 수 있어 거부한다", async () => {
  const response = await post([register, register]);

  assert.equal(response.status, 400);
});

// 서버는 본문을 못 읽고 SDK 만 읽는 종류를 받으면 묶음 차단과 등록 한도를 건너뜀
test("JSON 이 아닌 Content-Type 은 거부한다", async () => {
  for (const contentType of ["text/plain; a=application/json", "application/jsonx"]) {
    assert.equal((await post(register, ENDPOINT, contentType)).status, 415, contentType);
    assert.equal((await post([register, register], ENDPOINT, contentType)).status, 415, contentType);
  }
});

test("문자셋을 붙인 JSON Content-Type 은 받는다", async () => {
  const response = await post(toolCall("ping"), ENDPOINT, "application/json; charset=utf-8");

  assert.equal(response.status, 200);
});

test("등록 한도를 넘으면 등록만 막고 조회는 계속 받는다", async () => {
  assert.equal((await post(register)).status, 200);
  assert.equal((await post(register)).status, 429);
  assert.equal((await post(toolCall("ping"))).status, 200);
});

test("하루 등록 한도를 넘으면 등록만 막는다", async () => {
  const endpoint = `http://127.0.0.1:${DAILY_PORT}/mcp`;

  // 값이 빠진 호출은 API 로 가지 않아 공용 한도를 쓰지 않음
  for (const args of [{}, { brandName: "a", brandPositionName: "b", url: "  " }]) {
    assert.equal((await post(toolCall("jd_register", args), endpoint)).status, 200);
  }
  assert.equal((await post(register, endpoint)).status, 200);
  assert.equal((await post(register, endpoint)).status, 429);
  assert.equal((await post(toolCall("ping"), endpoint)).status, 200);
});

test("한도 설정이 잘못되면 서버를 시작하지 않는다", { timeout: 10_000 }, async () => {
  const [code] = await once(start(PORT + 2, { MCP_READ_RATE_LIMIT_PER_MIN: "abc" }), "exit");

  assert.equal(code, 1);
});
