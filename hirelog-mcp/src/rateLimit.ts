import { BlockList, isIPv6 } from "node:net";

export const RATE_LIMIT_WINDOW_MS = 60_000;
export const DAY_MS = 24 * 60 * 60_000;

type ClientRequest = {
  header(name: string): string | undefined;
  ip?: string;
};

// 같은 서버나 내부망의 프록시 주소. 컨테이너에서는 nginx 가 Docker 게이트웨이 주소로 보임
const PROXY_NETWORKS = new BlockList();
PROXY_NETWORKS.addSubnet("127.0.0.0", 8);
PROXY_NETWORKS.addSubnet("10.0.0.0", 8);
PROXY_NETWORKS.addSubnet("172.16.0.0", 12);
PROXY_NETWORKS.addSubnet("192.168.0.0", 16);
PROXY_NETWORKS.addAddress("::1", "ipv6");
PROXY_NETWORKS.addSubnet("fc00::", 7, "ipv6");

function isProxyAddress(address: string): boolean {
  // BlockList 는 ::ffff:a.b.c.d 도 IPv4 대역으로 판정
  return PROXY_NETWORKS.check(address, isIPv6(address) ? "ipv6" : "ipv4");
}

/**
 * 프록시가 적은 마지막 주소만 믿음. 앞쪽 주소와 Authorization 은 호출자가 마음대로 바꿀 수 있음.
 * 프록시 없이 직접 온 호출은 헤더 전체가 호출자 것이라 접속 주소를 씀
 */
export function clientKeyOf(req: ClientRequest): string {
  if (!req.ip || !isProxyAddress(req.ip)) {
    return req.ip || "unknown";
  }
  const lastForwarded = req.header("x-forwarded-for")?.split(",").at(-1)?.trim();
  return lastForwarded || req.ip;
}

/** 잘못된 값이면 시작을 막음. 제한이 꺼진 채 공개 서버가 뜨는 것보다 안전 */
export function readLimit(
  name: string,
  fallback: number,
  env: Record<string, string | undefined> = process.env
): number {
  const raw = env[name];
  const limit = raw === undefined ? fallback : Number(raw);
  if (!Number.isInteger(limit) || limit <= 0) {
    throw new Error(`${name} must be a positive integer: "${raw}"`);
  }
  return limit;
}

export class RateLimiter {
  // 받아들인 시각 목록(오래된 것부터). 고정 창은 경계에서 한도의 두 배가 통과함
  private readonly accepted = new Map<string, number[]>();

  constructor(
    private readonly limit: number,
    private readonly windowMs = RATE_LIMIT_WINDOW_MS
  ) {}

  tryAcquire(key: string, now = Date.now()): boolean {
    this.dropExpired(now);

    const times = this.accepted.get(key) ?? [];
    while (times.length > 0 && now - times[0] >= this.windowMs) {
      times.shift();
    }
    if (times.length >= this.limit) {
      return false;
    }
    times.push(now);
    this.accepted.set(key, times);
    return true;
  }

  // 공개 서버라 주소가 계속 늘어남. 지우지 않으면 메모리가 쌓임
  private dropExpired(now: number) {
    for (const [key, times] of this.accepted) {
      if (now - times[times.length - 1] >= this.windowMs) {
        this.accepted.delete(key);
      }
    }
  }
}
