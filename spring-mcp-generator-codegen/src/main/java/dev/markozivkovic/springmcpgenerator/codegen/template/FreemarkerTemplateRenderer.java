package dev.markozivkovic.springmcpgenerator.codegen.template;

import java.io.IOException;
import java.io.StringWriter;

import dev.markozivkovic.springmcpgenerator.core.validation.GeneratorValidationException;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import freemarker.template.TemplateExceptionHandler;

/**
 * FreeMarker-based renderer used for all generated text files.
 *
 * <p>Internal default implementation of the {@link TemplateRenderer} SPI.</p>
 */
public class FreemarkerTemplateRenderer implements TemplateRenderer {

    private final Configuration configuration;

    /**
     * Creates a renderer with the project's default FreeMarker configuration.
     */
    public FreemarkerTemplateRenderer() {
        this(defaultConfiguration());
    }

    /**
     * Creates a renderer with an explicit FreeMarker configuration.
     *
     * @param configuration preconfigured FreeMarker settings/template loader
     */
    public FreemarkerTemplateRenderer(final Configuration configuration) {
        this.configuration = configuration;
    }

    /**
     * Renders a generated text file from the named template and explicit template model.
     *
     * @param templateName the name of the template to render
     * @param model the template model used to render the template
     * @return the rendered text file contents
     * @throws GeneratorValidationException if the template rendering fails
     */
    @Override
    public String render(String templateName, Object model) {
        try {
            final Template template = configuration.getTemplate(templateName);
            final StringWriter writer = new StringWriter();
            template.process(model, writer);
            return writer.toString();
        } catch (IOException | TemplateException e) {
            throw new GeneratorValidationException("Failed to render template: " + templateName, e);
        }
    }

    /**
     * Default FreeMarker configuration settings used by the {@link FreemarkerTemplateRenderer}.
     * 
     * @return the default FreeMarker configuration
     */
    private static Configuration defaultConfiguration() {
        final Configuration configuration = new Configuration(Configuration.VERSION_2_3_34);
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
