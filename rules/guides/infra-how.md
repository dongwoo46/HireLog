# 원티드 집 중계기 설치 절차

## 1. Tailscale 접근 규칙

서버를 연결하기 전에 관리 화면의 Access controls 에서 바꾼다. 기본 규칙은 모든 기기끼리 모든 접속을 허용해, 그대로 두면 서버가 집 기기 전체에 접속할 수 있다. 규칙은 합쳐서 적용되므로 **기존의 전체 허용 항목(`acls` 와 `grants` 의 `"src": ["*"]`)은 지우고** 아래로 바꾼다.

```json
{
  "tagOwners": { "tag:hirelog-server": ["autogroup:admin"] },
  "grants": [
    { "src": ["autogroup:member"], "dst": ["*"], "ip": ["*"] },
    { "src": ["tag:hirelog-server"], "dst": ["<데스크탑 주소>", "<맥북 주소>"], "ip": ["tcp:8899"] }
  ]
}
```

기존 규칙에 `ssh` 항목이 있으면 그대로 둔다.

## 2. 집 기기

환경변수는 `home_relay.py` 맨 위에 있다. 항상 집에 있는 기기는 `RELAY_FIXED_LOCATION=true`, 들고 다니는 기기는 `RELAY_HOME_GATEWAY_MAC` 을 쓴다.

## 3. 서버

1. Tailscale 관리 화면의 Keys 에서 `tag:hirelog-server` 가 붙은 1회용 키를 만든다. Reusable 을 끄고 만료는 1일로 둔다. 키가 서버의 명령줄에 잠깐 보일 수 있어 짧게 쓰고 버린다.
2. GitHub 시크릿 `TAILSCALE_AUTH_KEY`, `CRAWL_RELAYS` 를 넣는다.
3. Actions 의 Connect Home Relay 를 실행한다.
4. Deploy Preprocess 를 실행한다. 수집기가 `CRAWL_RELAYS` 를 읽는다.

되돌릴 때는 `CRAWL_RELAYS` 를 지우고 Deploy Preprocess 를 실행한다.
