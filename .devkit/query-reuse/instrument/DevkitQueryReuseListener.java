// vendored from devkit v1.14.0 templates/query-reuse-runtime/jpa/DevkitQueryReuseListener.java
package devkit.queryreuse;

import java.util.ArrayList;
import java.util.List;
import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;

/**
 * datasource-proxy 리스너 — SQL 과 바인딩 값을 DevkitQueryReuse.record 로 넘김(Hibernate StatementInspector 는 값을 못 봐 값이 다른 반복을 중복으로 셈).
 * 시험 의존성: testImplementation("net.ttddyy:datasource-proxy:1.10") · 시험 설정에서 DataSource 를 감쌈:
 *   ProxyDataSourceBuilder.create(ds).listener(new DevkitQueryReuseListener()).build()
 */
public final class DevkitQueryReuseListener implements QueryExecutionListener {
  @Override
  public void beforeQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
    for (QueryInfo q : queryInfoList) {
      if (q.getParametersList().isEmpty()) {
        DevkitQueryReuse.record(q.getQuery(), List.of());
        continue;
      }
      for (List<ParameterSetOperation> set : q.getParametersList()) {
        List<Object> values = new ArrayList<>();
        for (ParameterSetOperation op : set) values.add(op.getArgs().length > 1 ? op.getArgs()[1] : null);
        DevkitQueryReuse.record(q.getQuery(), values);
      }
    }
  }

  @Override
  public void afterQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {}
}
