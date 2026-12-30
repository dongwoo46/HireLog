// vendored from devkit v1.14.0 templates/query-reuse-runtime/jpa/DevkitQueryReuseFilter.java
package devkit.queryreuse;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * 요청 하나 = 범위 하나 · 끝날 때 메서드 + 매칭된 라우트 틀(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)로 단위를 정함.
 * 실제 경로는 값이 들어 있어 안 씀(라우트를 못 찾으면 (no-route)). 시험 설정의 @Bean 으로만 등록 — 운영 설정에 넣지 않음.
 */
public final class DevkitQueryReuseFilter extends OncePerRequestFilter {
  @Override
  protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
    if (!DevkitQueryReuse.enabled()) {
      chain.doFilter(req, res);
      return;
    }
    try (DevkitQueryReuse.Scope s = DevkitQueryReuse.open()) {
      try {
        chain.doFilter(req, res);
      } finally {
        Object pattern = req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        s.unit(req.getMethod() + " " + (pattern != null ? pattern : "(no-route)"));
      }
    }
  }
}
