# hirelog-mcp

HireLog MCP 서버입니다. 로컬(`stdio`)과 원격 HTTP(`remote MCP`)를 지원합니다.

## 누가 쓸 수 있나

연결만 하면 누구나 로그인이나 토큰 없이 모든 도구를 씁니다. 등록과 내 목록 도구는 API 에 정해 둔 한 계정(`HIRELOG_MCP_MEMBER_ID`)으로 실행됩니다. 관리자 기능은 도구로 제공하지 않고, API 도 이 키에 일반 사용자 권한만 줍니다.

## 도구 목록

- `ping`, `hirelog_health`
- `search_jd`, `jd_list`, `jd_get_detail`: 공고 검색, 목록, 상세
- `jd_register`, `jd_register_text`: 공고 등록
- `my_applied_jd`, `my_saved_jd`: 지원한 공고, 저장한 공고
- `incident_list`: 장애 기록

## 환경 변수

공통:

- `HIRELOG_API_BASE_URL` (기본값: `https://hirelog.kro.kr`)
- `VITE_API_BASE_URL` (`HIRELOG_API_BASE_URL` 미설정 시 fallback)
- `HIRELOG_MCP_SERVICE_KEY`: 등록과 내 목록에 필요. API 서버의 같은 이름 값과 맞춰야 함

HTTP:

- `PORT` (기본값: `8787`)
- `HOST` (기본값: `0.0.0.0`)
- `MCP_PATH` (기본값: `/mcp`)
- `MCP_READ_RATE_LIMIT_PER_MIN` (기본값: `120`, 호출한 주소마다)
- `MCP_WRITE_RATE_LIMIT_PER_MIN` (기본값: `20`, 등록 도구 전체 합계)
- `MCP_WRITE_LIMIT_PER_DAY` (기본값: `200`, 등록 도구 전체 합계. 최근 24시간 기준이고 재시작하면 0부터 다시 셈. 필수 값이 빠진 호출은 세지 않음)

세 한도는 1 이상의 정수만 받는다. 다른 값이면 서버가 시작하지 않는다.

API 서버:

- `HIRELOG_MCP_SERVICE_KEY`: MCP 서버와 같은 긴 무작위 값
- `HIRELOG_MCP_MEMBER_ID`: MCP 가 쓸 회원 번호

## 빠른 로컬 실행

```bash
cd hirelog-mcp
npm install
npm run build
npm run start:http
```

## Docker 배포 (GitHub Actions)

워크플로우:

- `.github/workflows/deploy-mcp.yml`

동작:

1. Docker 이미지 빌드
2. GHCR(`ghcr.io/dongwoo46/hirelog-mcp`) 푸시
3. 서버에서 이미지 pull
4. 컨테이너 재기동

필수 GitHub Secrets:

- `SERVER_API_HOST`
- `SERVER_USER`
- `SERVER_SSH_KEY`
- `MCP_ENV_PROD`

`MCP_ENV_PROD` 예시:

```env
HIRELOG_API_BASE_URL=https://hirelog.kro.kr
HIRELOG_MCP_SERVICE_KEY=your-random-long-secret
PORT=8787
HOST=0.0.0.0
MCP_PATH=/mcp
```

## Nginx 연결

- `https://.../mcp` -> `http://127.0.0.1:8787/mcp` 프록시
- `X-Forwarded-For` 에 접속 주소를 덧붙여 전달 (`$proxy_add_x_forwarded_for`). 호출 제한이 이 값의 마지막 주소를 씀. 직접 접속한 상대가 사설·루프백 주소일 때만 이 헤더를 믿고, 공인 주소에서 직접 온 호출은 접속 주소를 씀

## 상태 확인

```bash
curl http://127.0.0.1:8787/
```

정상 응답:

- `hirelog-mcp http server is running`
