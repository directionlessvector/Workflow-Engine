package dev.dwe.sim.plant;

import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.TaskToken;
import dev.dwe.server.history.ActivityRow;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.service.ActivityService;
import dev.dwe.sim.SimCluster;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;

/**
 * Test-only planted bug (S3.1): "a completion trusts the row's current attempt instead of the token's", so a late answer
 * for an earlier attempt completes the attempt now in flight. It is the same effect as the source mutation
 * {@code stale-attempt-accepted} in {@code tools/plant.py}, applied from outside: a proxy around the server's
 * {@link ActivityService} rewrites the attempt in the token of {@code complete} to the one the row is on.
 *
 * <p>It lives in {@code dwe-sim/src/test}, so it is not in any jar that ships, and the only way to switch it on is to hand
 * it to {@link SimCluster.Options#withBeanWrapper}. The server reads no switch: nothing in dwe-server, dwe-sdk, dwe-common
 * or dwe-examples mentions it (see {@code PlantedBugIsTestOnlyTest}).
 */
public final class StaleAttemptAcceptedPlant implements SimCluster.BeanWrapper {

    @Override
    public Object wrap(Object bean, org.springframework.beans.factory.BeanFactory beans) {
        if (bean == null || bean.getClass() != ActivityService.class) {
            return bean;
        }
        ProxyFactory factory = new ProxyFactory(bean);
        factory.setProxyTargetClass(true);
        factory.addAdvice((MethodInterceptor) invocation -> {
            if (invocation.getMethod().getName().equals("complete") && invocation.getArguments().length == 1
                    && invocation.getArguments()[0] instanceof RespondActivityTaskCompletedRequest request) {
                TaskToken token = request.taskToken();
                var row = beans.getBean(HistoryStore.class)
                        .loadActivity(token.shardId(), token.workflowId(), token.runId(), token.scheduledEventId());
                if (row.isPresent() && row.get().state() == ActivityRow.STARTED && row.get().attempt() != token.attempt()) {
                    TaskToken current = new TaskToken(token.shardId(), token.workflowId(), token.runId(), token.scheduledEventId(), row.get().attempt());
                    return invocation.getMethod().invoke(invocation.getThis(), new RespondActivityTaskCompletedRequest(current, request.result()));
                }
            }
            return invocation.proceed();
        });
        return factory.getProxy();
    }
}
