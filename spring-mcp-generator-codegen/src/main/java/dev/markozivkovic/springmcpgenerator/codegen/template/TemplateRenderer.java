package dev.markozivkovic.springmcpgenerator.codegen.template;

/**
 * Renders generated text files from named templates and explicit template models.
 */
public interface TemplateRenderer {

    /**
     * Renders one named template using the provided model object.
     *
     * @param templateName template path relative to template root
     * @param model immutable/deterministic model consumed by the template
     * @return rendered text content
     */
    String render(final String templateName, final Object model);
}
