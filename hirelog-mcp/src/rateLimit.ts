export const RATE_LIMIT_WINDOW_MS = 60_000;
export const DAY_MS = 24 * 60 * 60_000;

type Counter = { count: number; windowStart: number };
type ClientRequest = {
  header(name: string): string | undefined;
  ip?: string;
};

/** 가장 가까운 프록시가 적은 마지막 주소만 믿음. 앞쪽 주소와 Authorization 은 호출자가 마음대로 바꿀 수 있음 */
export function clientKeyOf(req: ClientRequest): string {
  const lastForwarded = req.header("x-forwarded-for")?.split(",").at(-1)?.trim();
  return lastForwarded || req.ip || "unknown";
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
  private readonly counters = new Map<string, Counter>();

  constructor(
    private readonly limit: number,
    private readonly windowMs = RATE_LIMIT_WINDOW_MS
  ) {}

  tryAcquire(key: string, now = Date.now()): boolean {
    this.dropExpired(now);

    const counter = this.counters.get(key);
    if (!counter) {
      this.counters.set(key, { count: 1, windowStart: now });
      return true;
    }
    if (counter.count >= this.limit) {
      return false;
    }
    counter.count += 1;
    return true;
  }

  // 공개 서버라 주소가 계속 늘어남. 지우지 않으면 메모리가 쌓임
  private dropExpired(now: number) {
    for (const [key, counter] of this.counters) {
      if (now - counter.windowStart >= this.windowMs) {
        this.counters.delete(key);
      }
    }
  }
}
