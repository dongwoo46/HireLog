# Root-cause chain — MCP 등록 한도와 묶음 차단이 Content-Type 하나로 우회됨 (2회차 QA T1)

status: resolved

## 1. Chain

| Layer | Content |
|---|---|
| Symptom | `Content-Type`을 `text/plain; a=application/json`이나 `application/jsonx`로 보내면 등록 한도와 묶음 차단을 지나 등록이 실행됨. 요청 1번으로 50건 |
| Direct cause | `http.ts`의 `isWithinLimit`과 묶음 검사가 `req.body`만 봄. `express.json`은 이 종류를 읽지 않아 `req.body`가 비고, SDK는 본문을 따로 읽어 실행함 |
| Enabling structure | 검사하는 코드와 실행하는 코드가 본문을 따로 읽고, 받는 `Content-Type` 판정 기준이 서로 다름 |

## 2. Fix

| Item | Value |
|---|---|
| Site | `hirelog-mcp/src/http.ts#app.post` |
| Fixed layer | Enabling structure |
| Clause | label:missing-input-validation |
| Changed files | `hirelog-mcp/src/http.ts` |
| Measured | `npm test`(hirelog-mcp) · 16개 중 실패 1 → 실패 0 |
| Recurrence |  |
| Why the upper layer stays | n/a |

## 3. Siblings (other sites sharing the same cause)

| Item | Value |
|---|---|
| Search | `grep -n "req.body" hirelog-mcp/src/*.ts` 결과가 `http.ts` 한 파일 |

| Site (file:line) | Fixed / Left | Reason |
|---|---|---|
| hirelog-mcp/src/http.ts:34 | Fixed | 415 검사가 앞에서 돌아 `req.body`는 express가 읽은 값만 옴 |
