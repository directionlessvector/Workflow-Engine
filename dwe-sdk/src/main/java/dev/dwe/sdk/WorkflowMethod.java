package dev.dwe.sdk;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks the one entry point of a workflow interface. The workflow type is {@code name()}, or the
 * method name when {@code name} is left empty. The method takes zero or one argument.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface WorkflowMethod {

    String name() default "";
}
