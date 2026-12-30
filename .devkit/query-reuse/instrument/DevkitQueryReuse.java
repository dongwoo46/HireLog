// vendored from devkit v1.14.0 templates/query-reuse-runtime/jpa/DevkitQueryReuse.java
package devkit.queryreuse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

/**
 * devkit query-reuse 계측 핵심(JPA·Spring · 의존성 없음) — 조항 CS34 «요청 하나 안 같은 조회는 한 번» 의 실행 중 기록.
 * 시험·개발 실행에서만: 환경 변수 DEVKIT_QUERY_REUSE_RUNTIME=&lt;기록 파일&gt; 이 있을 때만 씀 · 운영 설정·기존 기능 코드는 안 건드림(시험 장치).
 * 기록 한 줄 = {kind:"query", unit, scope, key, shape, tag?} — 판정은 devkit query-reuse-runtime.js(도장 사본 .devkit/query-reuse/).
 * 값 원문은 안 남김: key = 프로세스마다 새 솔트의 sha256(SQL + 값) · shape = 리터럴·자리표시자를 ? 로 바꾼 SQL.
 * 범위 밖(시험 준비·앱 시작) 조회는 안 셈. 붙이는 법: DevkitQueryReuseListener(datasource-proxy) + DevkitQueryReuseFilter(서블릿) — 시험 설정 쪽에서만.
 * 정규화 규칙의 정본 = devkit rules/dev-team/guides/query-reuse-how.md — 노드·파이썬 템플릿과 같은 결과(tests/query-reuse-runtime-templates.test.js)
 */
public final class DevkitQueryReuse {
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final String SALT = hex(16);
  private static final ThreadLocal<Scope> SCOPE = new ThreadLocal<>();
  private static final ThreadLocal<String> TAG = new ThreadLocal<>();
  private static final Pattern LITERAL = Pattern.compile("'(?:[^']|'')*'");
  private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\d+|%\\(\\w+\\)s|%s|@p\\d+\\b|(?<![:\\w]):[A-Za-z_]\\w*");
  private static final Pattern NUMBER = Pattern.compile("\\b\\d+(?:\\.\\d+)?\\b");
  private static final Pattern LIST = Pattern.compile("\\?(?:\\s*,\\s*\\?)+");
  private static final Pattern SPACE = Pattern.compile("\\s+");
  /** 트랜잭션·세션 제어문 — 조회가 아니라 안 셈(리뷰 #3513 막음 4) */
  private static final Pattern CONTROL = Pattern.compile("^\\s*(?:BEGIN|START\\s+TRANSACTION|COMMIT|ROLLBACK|SAVEPOINT|RELEASE|SET|END)\\b", Pattern.CASE_INSENSITIVE);

  private DevkitQueryReuse() {}

  private static String hex(int bytes) {
    byte[] b = new byte[bytes];
    RANDOM.nextBytes(b);
    return HexFormat.of().formatHex(b);
  }

  private static String file() {
    String f = System.getenv("DEVKIT_QUERY_REUSE_RUNTIME");
    return f == null ? "" : f;
  }

  public static boolean enabled() {
    return !file().isEmpty();
  }

  /** SQL → 값 없는 모양. 순서 = 문자열 리터럴 → 자리표시자 → 숫자 → 목록 접기 → 공백 */
  public static String shapeOf(String sql) {
    String s = LITERAL.matcher(sql).replaceAll("?");
    s = PLACEHOLDER.matcher(s).replaceAll("?");
    s = NUMBER.matcher(s).replaceAll("?");
    s = LIST.matcher(s).replaceAll("?");
    return SPACE.matcher(s).replaceAll(" ").trim();
  }

  private static String key(String sql, List<?> params) {
    StringBuilder p = new StringBuilder();
    for (Object v : params) p.append(String.valueOf(v)).append('\u0001');
    try {
      byte[] d = MessageDigest.getInstance("SHA-256").digest((SALT + "\0" + sql + "\0" + p).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(d).substring(0, 32);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** 조회 한 번 기록 — 범위 밖·꺼짐이면 아무것도 안 함 */
  public static void record(String sql, List<?> params) {
    Scope s = SCOPE.get();
    if (s == null || !enabled() || CONTROL.matcher(sql).lookingAt()) return;
    s.lines.add(new String[] {key(sql, params), shapeOf(sql), TAG.get()});
  }

  /** 작업 단위 하나를 엶 — close 때 unit 으로 씀(unit 을 안 정하면 (no-unit)) */
  public static Scope open() {
    Scope s = new Scope(SCOPE.get());
    SCOPE.set(s);
    return s;
  }

  /** 세지 않는 조회 묶음: retry·poll·refocus·invalidate·pull-refresh·dev-strict */
  public static AutoCloseable tag(String name) {
    String prev = TAG.get();
    TAG.set(name);
    return () -> TAG.set(prev);
  }

  private static String json(String s) {
    StringBuilder b = new StringBuilder("\"");
    for (char c : s.toCharArray()) {
      if (c == '"' || c == '\\') b.append('\\').append(c);
      else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
      else b.append(c);
    }
    return b.append('"').toString();
  }

  /** 범위 하나 — try-with-resources 로 닫음 */
  public static final class Scope implements AutoCloseable {
    private final String id = hex(8);
    private final List<String[]> lines = new ArrayList<>();
    private final Scope parent;
    private String unit = "(no-unit)";

    private Scope(Scope parent) {
      this.parent = parent;
    }

    public void unit(String u) {
      this.unit = u;
    }

    @Override
    public void close() throws IOException {
      if (parent == null) SCOPE.remove(); else SCOPE.set(parent);
      if (lines.isEmpty() || !enabled()) return;
      StringBuilder out = new StringBuilder();
      for (String[] l : lines) {
        out.append("{\"kind\":\"query\",\"unit\":").append(json(unit)).append(",\"scope\":").append(json(id))
            .append(",\"key\":").append(json(l[0])).append(",\"shape\":").append(json(l[1]));
        if (l[2] != null) out.append(",\"tag\":").append(json(l[2]));
        out.append("}\n");
      }
      // 한 번의 APPEND write — 버퍼 쓰기는 나뉘어 병렬 포크의 줄과 섞임(리뷰 #3513 후속)
      Files.write(Path.of(file()), out.toString().getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
  }
}
