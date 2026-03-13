package dev.markozivkovic.springmcpgenerator.codegen.template;

/**
 * Renders generated text files from named templates and explicit template models.
 */
public interface TemplateRenderer {

    String render(final String templateName, final Object model);
}
