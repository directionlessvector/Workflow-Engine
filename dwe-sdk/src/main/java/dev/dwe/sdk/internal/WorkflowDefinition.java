package dev.dwe.sdk.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.WorkflowMethod;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/** A registered workflow: its type name and how to run one instance of it on a JSON input. */
public final class WorkflowDefinition {

    private final String name;
    private final Method method;
    private final Supplier<?> factory;

    private WorkflowDefinition(String name, Method method, Supplier<?> factory) {
        this.name = name;
        this.method = method;
        this.factory = factory;
    }

    public static <I> WorkflowDefinition of(Class<I> workflowInterface, Supplier<? extends I> factory) {
        List<Method> entries = Arrays.stream(workflowInterface.getMethods())
                .filter(m -> m.isAnnotationPresent(WorkflowMethod.class))
                .toList();
        if (entries.size() != 1) {
            throw new IllegalArgumentException(workflowInterface.getName() + " must have exactly one @WorkflowMethod, found "
                    + entries.size());
        }
        Method m = entries.get(0);
        if (m.getParameterCount() > 1) {
            throw new IllegalArgumentException("the workflow method takes zero or one argument");
        }
        m.setAccessible(true);
        String declared = m.getAnnotation(WorkflowMethod.class).name();
        return new WorkflowDefinition(declared.isBlank() ? m.getName() : declared, m, factory);
    }

    public String name() {
        return name;
    }

    /** Runs a fresh instance's workflow method. Must be called on a workflow thread. */
    JsonNode invoke(JsonNode input) {
        try {
            Object instance = factory.get();
            Object result;
            if (method.getParameterCount() == 0) {
                result = method.invoke(instance);
            } else {
                // Typed as Object on purpose: convertValue's generic return would otherwise be
                // inferred as Object[] by the varargs call below.
                Object argument = DweJson.mapper().convertValue(
                        input, DweJson.mapper().getTypeFactory().constructType(method.getGenericParameterTypes()[0]));
                result = method.invoke(instance, argument);
            }
            return method.getReturnType() == void.class || result == null
                    ? NullNode.instance
                    : DweJson.mapper().valueToTree(result);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Error error) {
                throw error; // includes DestroyedError: it must unwind untouched
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(cause);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
