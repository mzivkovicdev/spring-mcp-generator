package ${basePackage}.client;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import ${basePackage}.config.UpstreamApiProperties;

@Component
public class UpstreamApiClient {

    private final RestClient restClient;

    public UpstreamApiClient(RestClient.Builder restClientBuilder, UpstreamApiProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getConnectTimeoutMs());
        requestFactory.setReadTimeout(properties.getReadTimeoutMs());

        this.restClient = restClientBuilder
                .requestFactory(requestFactory)
                .baseUrl(properties.getBaseUrl())
                .build();
    }

    public Map<String, Object> invoke(String operationId, Map<String, Object> input) {
        Map<String, Object> safeInput = input == null ? Map.of() : input;
        return switch (operationId) {
<#if tools?size == 0>
            default -> throw new IllegalArgumentException("Unsupported operationId for generated client: " + operationId);
<#else>
<#list tools as tool>
            case "${tool.operationId?j_string}" -> ${tool.clientMethodName}(safeInput);
</#list>
            default -> throw new IllegalArgumentException("Unsupported operationId for generated client: " + operationId);
</#if>
        };
    }

<#list tools as tool>
    private Map<String, Object> ${tool.clientMethodName}(Map<String, Object> input) {
        String resolvedPath = resolvePath(
                "${tool.path?j_string}",
                input,
                List.of(<#list tool.pathFields as field>new ParameterBinding("${field.inputName?j_string}", "${field.parameterName?j_string}", ${field.required?c})<#if field_has_next>, </#if></#list>)
        );
        String uri = buildUri(
                resolvedPath,
                input,
                List.of(<#list tool.queryFields as field>new ParameterBinding("${field.inputName?j_string}", "${field.parameterName?j_string}", ${field.required?c})<#if field_has_next>, </#if></#list>)
        );
        Map<String, String> outboundHeaders = buildHeaders(
                input,
                List.of(<#list tool.headerFields as field>new HeaderBinding("${field.inputName?j_string}", "${field.headerName?j_string}", ${field.required?c})<#if field_has_next>, </#if></#list>)
        );

<#if tool.httpMethod == "GET">
        RestClient.RequestHeadersSpec<?> request = this.restClient.get().uri(uri);
        applyHeaders(request, outboundHeaders);
<#if tool.responseNoContent>
        request.retrieve().toBodilessEntity();
        return noContentResponse();
<#else>
        Object responseBody = request.retrieve().body(Object.class);
        return toOutputMap(responseBody);
</#if>
<#elseif tool.httpMethod == "DELETE">
        RestClient.RequestHeadersSpec<?> request = this.restClient.delete().uri(uri);
        applyHeaders(request, outboundHeaders);
<#if tool.responseNoContent>
        request.retrieve().toBodilessEntity();
        return noContentResponse();
<#else>
        Object responseBody = request.retrieve().body(Object.class);
        return toOutputMap(responseBody);
</#if>
<#elseif tool.httpMethod == "POST" || tool.httpMethod == "PUT" || tool.httpMethod == "PATCH">
        Map<String, Object> requestBody = buildRequestBody(
                input,
                List.of(<#list tool.bodyFields as field>new BodyField("${field.inputName?j_string}", ${field.required?c})<#if field_has_next>, </#if></#list>)
        );

        RestClient.RequestBodySpec request = <#if tool.httpMethod == "POST">this.restClient.post().uri(uri)<#elseif tool.httpMethod == "PUT">this.restClient.put().uri(uri)<#else>this.restClient.patch().uri(uri)</#if>;
        applyHeaders(request, outboundHeaders);
        RestClient.ResponseSpec responseSpec;
        if (requestBody.isEmpty()) {
            responseSpec = request.retrieve();
        } else {
            responseSpec = request.contentType(MediaType.APPLICATION_JSON).body(requestBody).retrieve();
        }

<#if tool.responseNoContent>
        responseSpec.toBodilessEntity();
        return noContentResponse();
<#else>
        Object responseBody = responseSpec.body(Object.class);
        return toOutputMap(responseBody);
</#if>
</#if>
    }

</#list>
    private String resolvePath(String pathTemplate, Map<String, Object> input, List<ParameterBinding> pathBindings) {
        String resolvedPath = pathTemplate;
        for (ParameterBinding binding : pathBindings) {
            Object value = binding.required() ? requireInput(input, binding.inputName()) : input.get(binding.inputName());
            if (value == null) {
                continue;
            }
            String encodedValue = UriUtils.encodePathSegment(String.valueOf(value), StandardCharsets.UTF_8);
            resolvedPath = resolvedPath.replace("{" + binding.parameterName() + "}", encodedValue);
        }
        return resolvedPath;
    }

    private String buildUri(String resolvedPath, Map<String, Object> input, List<ParameterBinding> queryBindings) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(resolvedPath);
        for (ParameterBinding binding : queryBindings) {
            Object value = binding.required() ? requireInput(input, binding.inputName()) : input.get(binding.inputName());
            if (value == null) {
                continue;
            }
            builder.queryParam(binding.parameterName(), value);
        }
        return builder.build(true).toUriString();
    }

    private Map<String, String> buildHeaders(Map<String, Object> input, List<HeaderBinding> headerBindings) {
        Map<String, String> headers = new LinkedHashMap<>();
        for (HeaderBinding binding : headerBindings) {
            Object value = binding.required() ? requireInput(input, binding.inputName()) : input.get(binding.inputName());
            if (value == null) {
                continue;
            }
            headers.put(binding.headerName(), String.valueOf(value));
        }
        return headers;
    }

    private void applyHeaders(RestClient.RequestHeadersSpec<?> request, Map<String, String> headerBindings) {
        if (headerBindings.isEmpty()) {
            return;
        }
        request.headers(httpHeaders -> headerBindings.forEach(httpHeaders::set));
    }

    private Map<String, Object> buildRequestBody(Map<String, Object> input, List<BodyField> bodyFields) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (BodyField field : bodyFields) {
            Object value = field.required() ? requireInput(input, field.inputName()) : input.get(field.inputName());
            if (value == null) {
                continue;
            }
            putNestedBodyValue(body, field.inputName(), value);
        }
        return body;
    }

    @SuppressWarnings("unchecked")
    private void putNestedBodyValue(Map<String, Object> body, String dottedName, Object value) {
        String[] parts = dottedName.split("\\.");
        Map<String, Object> current = body;

        for (int i = 0; i < parts.length - 1; i++) {
            String part = parts[i];
            Object existing = current.get(part);
            if (existing instanceof Map<?, ?> existingMap) {
                current = (Map<String, Object>) existingMap;
                continue;
            }
            Map<String, Object> nested = new LinkedHashMap<>();
            current.put(part, nested);
            current = nested;
        }

        current.put(parts[parts.length - 1], value);
    }

    private Object requireInput(Map<String, Object> input, String inputName) {
        if (!input.containsKey(inputName) || input.get(inputName) == null) {
            throw new IllegalArgumentException("Missing required MCP tool input field: " + inputName);
        }
        return input.get(inputName);
    }

    private Map<String, Object> toOutputMap(Object responseBody) {
        if (responseBody == null) {
            return new LinkedHashMap<>();
        }
        if (responseBody instanceof Map<?, ?> responseMap) {
            Map<String, Object> output = new LinkedHashMap<>();
            responseMap.forEach((key, value) -> output.put(String.valueOf(key), value));
            return output;
        }
        Map<String, Object> wrapped = new LinkedHashMap<>();
        wrapped.put("result", responseBody);
        return wrapped;
    }

    private Map<String, Object> noContentResponse() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "NO_CONTENT");
        return response;
    }

    private record ParameterBinding(String inputName, String parameterName, boolean required) {
    }

    private record HeaderBinding(String inputName, String headerName, boolean required) {
    }

    private record BodyField(String inputName, boolean required) {
    }
}
