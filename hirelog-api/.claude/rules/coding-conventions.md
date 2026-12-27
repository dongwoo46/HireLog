# hirelog-api 로그 패턴

## 로그 패턴

```kotlin
log.info("[{DOMAIN}_{ACTION}] key1={}, key2={}", val1, val2)
```

예시:
- `[BOARD_CREATED] id={}, memberId={}`
- `[REPORT_RESOLVED] id={}, adminMemberId={}`
- `[JD_PREPROCESS_FAIL_HANDLED] requestId={}, errorCode={}`
