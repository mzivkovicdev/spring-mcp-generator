package dev.markozivkovic.springmcpgenerator.codegen.template;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;

class FreemarkerTemplateRendererTest {

    @Test
    void rendersPomTemplateWithModelValues() {
        final TemplateRenderer renderer = new FreemarkerTemplateRenderer();

        final Map<String, Object> model = new LinkedHashMap<>();
        model.put("project", new GeneratorProjectSpec(
                "dev.markozivkovic",
                "order-mcp-server",
                "0.1.0-SNAPSHOT",
                "dev.markozivkovic.generated.orders",
                "Order MCP Server",
                "Generated MCP server"
        ));

        final String rendered = renderer.render("project/pom.xml.ftl", model);

        assertTrue(rendered.contains("<artifactId>order-mcp-server</artifactId>"));
        assertTrue(rendered.contains("<name>Order MCP Server</name>"));
        assertFalse(rendered.contains("${project.artifactId}"));
    }
}
