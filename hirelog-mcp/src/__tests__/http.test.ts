import assert from "node:assert/strict";
import { spawn, type ChildProcess } from "node:child_process";
import { once } from "node:events";
import { after, before, test } from "node:test";

const PORT = 18787;
const ENDPOINT = `http://127.0.0.1:${PORT}/mcp`;
let server: ChildProcess;

before(async () => {
  server = spawn(process.execPath, ["--import", "tsx", "src/http.ts"], {
    env: {
      ...process.env,
      PORT: String(PORT),
      HOST: "127.0.0.1",
      // 닿지 않는 주소: 실제 API 로 나가지 않게 함
      HIRELOG_API_BASE_URL: "http://127.0.0.1:1",
      HIRELOG_MCP_SERVICE_KEY: "test-key",
      MCP_WRITE_RATE_LIMIT_PER_MIN: "1"
    },
    stdio: ["ignore", "pipe", "inherit"]
  });
  await once(server.stdout!, "data");
});

after(() => {
  server.kill();
});

function post(body: unknown) {
  return fetch(ENDPOINT, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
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

test("등록 한도를 넘으면 등록만 막고 조회는 계속 받는다", async () => {
  assert.equal((await post(register)).status, 200);
  assert.equal((await post(register)).status, 429);
  assert.equal((await post(toolCall("ping"))).status, 200);
});
