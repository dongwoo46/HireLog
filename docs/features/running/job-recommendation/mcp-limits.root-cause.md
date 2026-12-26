# Root-cause chain — MCP 호출 한도가 빈 호출에 소모되고, 창 경계와 주소 헤더로 넘어감 (2회차 QA T18~T20)

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | 값이 빠진 등록 호출도 공용 한도를 씀. 하루 창 끝에서 2초에 한도의 두 배가 통과함. 프록시 없이 직접 온 호출은 `X-Forwarded-For`를 바꿔 읽기 한도를 피함 |
| Direct cause | `http.ts`가 도구 이름만 보고 차감함. `rateLimit.ts`가 첫 호출부터 고정 창을 셈. `clientKeyOf`가 접속 상대를 보지 않고 헤더를 씀 |
| Enabling structure | 한도 계층이 «등록이 실제로 일어나는 조건»과 «프록시가 누구인지»를 모르는 채 요청 겉모양만 봄 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `hirelog-mcp/src/rateLimit.ts#RateLimiter` |
| Fixed layer | Enabling structure |
| Clause | label:missing-input-validation |
| Changed files | `hirelog-mcp/src/rateLimit.ts` · `hirelog-mcp/src/server.ts` · `hirelog-mcp/src/http.ts` |
| Measured | `npm test`(hirelog-mcp) · 18개 중 실패 3 → 실패 0 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -rn "RateLimiter\|clientKeyOf\|reachesRegisterApi" hirelog-mcp/src` |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| hirelog-mcp/src/http.ts:11 | Fixed | 읽기·분당·하루 한도가 모두 같은 클래스라 이동 창이 함께 적용됨 |
