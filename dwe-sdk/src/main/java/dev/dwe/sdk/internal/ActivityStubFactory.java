package dev.dwe.sdk.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.ActivityOptions;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

public final class ActivityStubFactory {

    private ActivityStubFactory() {}

    @SuppressWarnings("unchecked")
    public static <T> T create(Class<T> activityInterface, ActivityOptions options) {
        if (!activityInterface.isInterface()) {
            throw new IllegalArgumentException(activityInterface.getName() + " must be an interface");
        }
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> "ActivityStub(" + activityInterface.getSimpleName() + ")";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            }
            return invoke(method, args, options);
        };
        return (T) Proxy.newProxyInstance(
                activityInterface.getClassLoader(), new Class<?>[] {activityInterface}, handler);
    }

    private static Object invoke(Method method, Object[] args, ActivityOptions options) {
        if (method.getParameterCount() > 1) {
            throw new IllegalArgumentException("activity method " + method.getName()
                    + " has " + method.getParameterCount() + " parameters; the payload is one value");
        }
        WorkflowContext ctx = WorkflowContext.current();
        JsonNode input = args == null || args.length == 0 ? NullNode.instance : DweJson.mapper().valueToTree(args[0]);
        return ctx.executeActivity(method.getName(), input, options, method.getGenericReturnType());
    }
}
