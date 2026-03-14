package dev.markozivkovic.springmcpgenerator.scannerservice.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a service method as an MCP tool candidate for service-driven generation.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface McpTool {

    /**
     * Optional explicit tool name override.
     */
    String name() default "";

    /**
     * Optional explicit description override.
     */
    String description() default "";

    /**
     * Whether this annotated method is exposed for generation.
     */
    boolean enabled() default true;

    /**
     * Optional method-level tags merged into canonical tool tags.
     */
    String[] tags() default {};
}
