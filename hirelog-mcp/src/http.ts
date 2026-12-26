import { createMcpExpressApp } from "@modelcontextprotocol/sdk/server/express.js";
import { StreamableHTTPServerTransport } from "@modelcontextprotocol/sdk/server/streamableHttp.js";
import { DAY_MS, RateLimiter, clientKeyOf, readLimit } from "./rateLimit.js";
import { createHirelogServer, reachesRegisterApi } from "./server.js";

const PORT = Number(process.env.PORT ?? 8787);
const HOST = process.env.HOST ?? "0.0.0.0";
const MCP_PATH = process.env.MCP_PATH ?? "/mcp";

const readLimiter = new RateLimiter(readLimit("MCP_READ_RATE_LIMIT_PER_MIN", 120));
// 등록은 모두 한 계정으로 들어가므로 호출자별이 아니라 전체를 합쳐 제한
const registerLimiter = new RateLimiter(readLimit("MCP_WRITE_RATE_LIMIT_PER_MIN", 20));
// 분당 한도만 있으면 하루 28,800건까지 쌓임. 서버를 다시 시작하면 0부터 다시 셈
const dailyRegisterLimiter = new RateLimiter(readLimit("MCP_WRITE_LIMIT_PER_DAY", 200), DAY_MS);
const REGISTER_KEY = "all";

function sendError(res: any, httpStatus: number, code: number, message: string) {
  res.status(httpStatus).json({
    jsonrpc: "2.0",
    error: { code, message },
    id: null
  });
}

function isRegisterCall(body: any): boolean {
  const toolName = body?.params?.name;
  return (
    body?.method === "tools/call" &&
    typeof toolName === "string" &&
    reachesRegisterApi(toolName, body.params.arguments ?? {})
  );
}

function isWithinLimit(req: any): boolean {
  if (!readLimiter.tryAcquire(clientKeyOf(req))) {
    return false;
  }
  if (!isRegisterCall(req.body)) {
    return true;
  }
  return registerLimiter.tryAcquire(REGISTER_KEY) && dailyRegisterLimiter.tryAcquire(REGISTER_KEY);
}

const app = createMcpExpressApp({ host: HOST });

app.post(MCP_PATH, async (req: any, res: any) => {
  // express 가 못 읽는 종류는 req.body 가 비고 SDK 만 본문을 읽어, 아래 검사 둘을 건너뜀
  if (!req.is("application/json")) {
    sendError(res, 415, -32000, "Content-Type must be application/json");
    return;
  }
  // 여러 호출을 묶어 보내면 등록 횟수 제한을 피할 수 있음
  if (Array.isArray(req.body)) {
    sendError(res, 400, -32600, "Batch requests are not supported");
    return;
  }
  if (!isWithinLimit(req)) {
    sendError(res, 429, -32029, "Rate limit exceeded");
    return;
  }

  const server = createHirelogServer();
  const transport = new StreamableHTTPServerTransport({
    sessionIdGenerator: undefined
  });

  try {
    await server.connect(transport);
    await transport.handleRequest(req, res, req.body);
  } catch (error) {
    console.error("Error handling MCP request:", error);
    if (!res.headersSent) {
      sendError(res, 500, -32603, "Internal server error");
    }
  } finally {
    res.on("close", () => {
      transport.close();
      server.close();
    });
  }
});

app.get(MCP_PATH, async (_req: any, res: any) => {
  sendError(res, 405, -32000, "Method not allowed.");
});

app.delete(MCP_PATH, async (_req: any, res: any) => {
  sendError(res, 405, -32000, "Method not allowed.");
});

app.get("/", (_req: any, res: any) => {
  res.status(200).send("hirelog-mcp http server is running");
});

app.listen(PORT, HOST, (error?: Error) => {
  if (error) {
    console.error("Failed to start MCP HTTP server:", error);
    process.exit(1);
  }
  console.log(`hirelog-mcp http listening on http://${HOST}:${PORT}${MCP_PATH}`);
});
