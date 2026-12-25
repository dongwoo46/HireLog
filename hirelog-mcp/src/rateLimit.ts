export const RATE_LIMIT_WINDOW_MS = 60_000;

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

export class RateLimiter {
  private readonly counters = new Map<string, Counter>();

  constructor(private readonly limit: number) {}

  /** limit 이 0 이하거나 숫자가 아니면 제한 없음 */
  tryAcquire(key: string, now = Date.now()): boolean {
    if (!Number.isFinite(this.limit) || this.limit <= 0) {
      return true;
    }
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
      if (now - counter.windowStart >= RATE_LIMIT_WINDOW_MS) {
        this.counters.delete(key);
      }
    }
  }
}
