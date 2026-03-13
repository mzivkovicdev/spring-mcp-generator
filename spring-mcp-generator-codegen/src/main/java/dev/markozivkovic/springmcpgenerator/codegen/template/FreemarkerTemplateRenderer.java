package dev.markozivkovic.springmcpgenerator.codegen.template;

import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import freemarker.template.TemplateExceptionHandler;

import java.io.IOException;
import java.io.StringWriter;
import java.util.Objects;

/**
 * FreeMarker-based renderer used for all generated text files.
 */
public class FreemarkerTemplateRenderer implements TemplateRenderer {

    private final Configuration configuration;

    public FreemarkerTemplateRenderer() {
        this(defaultConfiguration());
    }

    public FreemarkerTemplateRenderer(Configuration configuration) {
        this.configuration = Objects.requireNonNull(configuration, "configuration must not be null");
    }

    @Override
    public String render(String templateName, Object model) {
        try {
            Template template = configuration.getTemplate(templateName);
            StringWriter writer = new StringWriter();
            template.process(model, writer);
            return writer.toString();
        } catch (IOException | TemplateException e) {
            throw new GeneratorValidationException("Failed to render template: " + templateName, e);
        }
    }

    private static Configuration defaultConfiguration() {
        Configuration configuration = new Configuration(Configuration.VERSION_2_3_34);
        configuration.setClassLoaderForTemplateLoading(FreemarkerTemplateRenderer.class.getClassLoader(), "templates");
        configuration.setDefaultEncoding("UTF-8");
        configuration.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        configuration.setLogTemplateExceptions(false);
        configuration.setWrapUncheckedExceptions(true);
        configuration.setFallbackOnNullLoopVariable(false);
        configuration.setNumberFormat("computer");
        return configuration;
    }
}
