# hirelog-api 시험
<!-- devkit:pointer
path: ^hirelog-api/src/test/
why: mockk relaxed 로 엔티티를 만들 때의 함정
-->
<!-- devkit:scope repo-only -->

`mockk(relaxed = true)` 주의:
- `enum` 타입 필드는 반드시 명시 (`careerType`, ...)
