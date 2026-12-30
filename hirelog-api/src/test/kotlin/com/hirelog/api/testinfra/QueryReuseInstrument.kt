package com.hirelog.api.testinfra

import devkit.queryreuse.DevkitQueryReuse
import devkit.queryreuse.DevkitQueryReuseListener
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder
import org.aopalliance.intercept.MethodInterceptor
import org.aopalliance.intercept.MethodInvocation
import org.springframework.aop.framework.Advised
import org.springframework.aop.framework.ProxyFactory
import org.springframework.aop.support.AopUtils
import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.stereotype.Service
import javax.sql.DataSource

/**
 * 같은 조회 반복 계측(CS34). DEVKIT_QUERY_REUSE_RUNTIME 이 있을 때만 동작
 *
 * DB 시험은 HTTP 를 지나지 않아 DevkitQueryReuseFilter 로는 기록 0건, 서비스 호출 하나를 단위로 셈
 */
class QueryReuseInstrument : BeanPostProcessor {
    override fun postProcessAfterInitialization(
        bean: Any,
        beanName: String,
    ): Any =
        when {
            !DevkitQueryReuse.enabled() -> bean
            bean is DataSource -> ProxyDataSourceBuilder.create(bean).listener(DevkitQueryReuseListener()).build()
            isService(bean) -> withScope(bean)
            else -> bean
        }

    private fun isService(bean: Any) = AnnotatedElementUtils.hasAnnotation(AopUtils.getTargetClass(bean), Service::class.java)

    private fun withScope(bean: Any): Any {
        // 이미 트랜잭션 프록시면 그 바깥쪽에 추가. 두 겹 프록시 방지
        if (bean is Advised && !bean.isFrozen) {
            bean.addAdvice(0, ScopePerCall)
            return bean
        }
        return ProxyFactory(bean).apply { isProxyTargetClass = true }.also { it.addAdvice(ScopePerCall) }.proxy
    }
}

/** 가장 바깥 서비스 호출만 단위. 안에서 부른 서비스의 조회도 같은 단위로 셈 */
private object ScopePerCall : MethodInterceptor {
    private val inside = ThreadLocal<Boolean>()

    override fun invoke(call: MethodInvocation): Any? {
        if (inside.get() == true) return call.proceed()
        inside.set(true)
        try {
            return DevkitQueryReuse.open().use { scope ->
                scope.unit("${call.method.declaringClass.simpleName}.${call.method.name}")
                call.proceed()
            }
        } finally {
            inside.remove()
        }
    }
}
