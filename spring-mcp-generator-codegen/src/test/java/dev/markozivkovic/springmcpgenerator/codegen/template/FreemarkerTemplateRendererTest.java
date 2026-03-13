package dev.markozivkovic.springmcpgenerator.codegen.template;

import dev.markozivkovic.springmcpgenerator.core.model.GeneratorProjectSpec;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreemarkerTemplateRendererTest {

    @Test
    void rendersPomTemplateWithModelValues() {
        TemplateRenderer renderer = new FreemarkerTemplateRenderer();

        Map<String, Object> model = new LinkedHashMap<>();
        model.put("project", new GeneratorProjectSpec(
                "dev.markozivkovic",
                "order-mcp-server",
                "0.1.0-SNAPSHOT",
                "dev.markozivkovic.generated.orders",
                "Order MCP Server",
                "Generated MCP server"
        ));

        String rendered = renderer.render("project/pom.xml.ftl", model);

        assertTrue(rendered.contains("<artifactId>order-mcp-server</artifactId>"));
        assertTrue(rendered.contains("<name>Order MCP Server</name>"));
        assertFalse(rendered.contains("${project.artifactId}"));
    }
}
