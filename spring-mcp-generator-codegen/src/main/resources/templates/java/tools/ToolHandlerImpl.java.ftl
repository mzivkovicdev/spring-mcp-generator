package ${basePackage}.tools;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import ${basePackage}.client.UpstreamApiClient;
import ${basePackage}.config.ToolRegistration;
import ${basePackage}.governance.ToolInvocationGovernance;

@Component
public class ${tool.className} implements ToolHandler {

    private final UpstreamApiClient upstreamApiClient;
    private final ToolInvocationGovernance governance;

    public ${tool.className}(UpstreamApiClient upstreamApiClient, ToolInvocationGovernance governance) {
        this.upstreamApiClient = upstreamApiClient;
        this.governance = governance;
    }

    @Override
    public ToolRegistration registration() {
        return new ToolRegistration(
                "${tool.toolName?j_string}",
                "${tool.description?j_string}",
                "${tool.httpMethod?j_string}",
                "${tool.path?j_string}",
                ${tool.enabled?c},
                ${tool.exposed?c},
                "${tool.exposureLevel?j_string}",
                List.of(<#list tool.tags as tag>"${tag?j_string}"<#if tag_has_next>, </#if></#list>),
                ${tool.authRequired?c},
                ${tool.auditEnabled?c},
                List.of(<#list tool.auditMaskFields as field>"${field?j_string}"<#if field_has_next>, </#if></#list>),
                <#if tool.requestsPerMinute??>${tool.requestsPerMinute?c}<#else>null</#if>
        );
    }

    @Override
    public Map<String, Object> handle(Map<String, Object> input) {
        ToolRegistration registration = registration();
        Map<String, Object> governedInput = governance.beforeInvocation(registration, input);

        // Input fields inferred from canonical mapping:
<#if tool.inputFields?size == 0>
        // - no explicit input fields mapped
<#else>
<#list tool.inputFields as field>
        // - ${field.name} (${field.type}, source=${field.source}, required=${field.required?c}<#if field.itemType?has_content>, itemType=${field.itemType}</#if><#if field.schemaRef?has_content>, schemaRef=${field.schemaRef}</#if>)
</#list>
</#if>
        // Output schema inferred from canonical mapping: ${tool.outputSchemaType}
<#if tool.outputFields?size == 0>
        // - no explicit output fields mapped
<#else>
<#list tool.outputFields as field>
        // - ${field.name} (${field.type}, source=${field.source}, required=${field.required?c}<#if field.itemType?has_content>, itemType=${field.itemType}</#if><#if field.schemaRef?has_content>, schemaRef=${field.schemaRef}</#if>)
</#list>
</#if>
        try {
            Map<String, Object> output = upstreamApiClient.invoke("${tool.operationId?j_string}", governedInput);
            governance.onInvocationSuccess(registration, governedInput, output);
            return output;
        } catch (RuntimeException ex) {
            governance.onInvocationFailure(registration, governedInput, ex);
            throw ex;
        }
    }
}
