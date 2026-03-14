package dev.markozivkovic.springmcpgenerator.scannerservice.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Optional class-level metadata for MCP tool service scanning.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface McpToolService {

    /**
     * Optional default tags merged into all {@link McpTool}-annotated methods.
     */
    String[] tags() default {};
}
