import assert from "node:assert/strict";
import { test } from "node:test";
import { DAY_MS, RATE_LIMIT_WINDOW_MS, RateLimiter, clientKeyOf, readLimit } from "../rateLimit.js";

const request = (headers: Record<string, string>, ip = "10.0.0.1") => ({
  header: (name: string) => headers[name],
  ip
});

test("호출자가 바꿀 수 있는 앞쪽 주소와 Authorization 은 무시한다", () => {
  const first = clientKeyOf(request({ "x-forwarded-for": "1.1.1.1, 9.9.9.9", authorization: "Bearer a" }));
  const second = clientKeyOf(request({ "x-forwarded-for": "2.2.2.2, 9.9.9.9", authorization: "Bearer b" }));

  assert.equal(first, "9.9.9.9");
  assert.equal(second, first);
  assert.equal(clientKeyOf(request({})), "10.0.0.1");
});

test("한도를 넘으면 막고 1분이 지나면 다시 받는다", () => {
  const limiter = new RateLimiter(2);

  assert.deepEqual([0, 1, 2].map((now) => limiter.tryAcquire("a", now)), [true, true, false]);
  assert.equal(limiter.tryAcquire("b", 2), true);
  assert.equal(limiter.tryAcquire("a", RATE_LIMIT_WINDOW_MS), true);
});

test("하루 한도는 1분이 지나도 풀리지 않는다", () => {
  const limiter = new RateLimiter(1, DAY_MS);

  assert.equal(limiter.tryAcquire("a", 0), true);
  assert.equal(limiter.tryAcquire("a", RATE_LIMIT_WINDOW_MS), false);
  assert.equal(limiter.tryAcquire("a", DAY_MS), true);
});

test("한도 설정이 잘못되면 제한을 끄지 않고 어느 값인지 알린다", () => {
  for (const raw of ["abc", "", "0", "-1", "1.5", "Infinity"]) {
    assert.throws(() => readLimit("SOME_LIMIT", 5, { SOME_LIMIT: raw }), /SOME_LIMIT/, raw);
  }
  assert.equal(readLimit("SOME_LIMIT", 5, {}), 5);
  assert.equal(readLimit("SOME_LIMIT", 5, { SOME_LIMIT: "7" }), 7);
});
