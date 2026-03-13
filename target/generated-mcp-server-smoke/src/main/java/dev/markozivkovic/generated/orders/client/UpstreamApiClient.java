package dev.markozivkovic.generated.orders.client;

import dev.markozivkovic.generated.orders.config.UpstreamApiProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class UpstreamApiClient {

    private final RestClient restClient;

    public UpstreamApiClient(RestClient.Builder restClientBuilder, UpstreamApiProperties properties) {
        this.restClient = restClientBuilder.baseUrl(properties.getBaseUrl()).build();
    }

    public Map<String, Object> invoke(String operationId, Map<String, Object> input) {
        // Extension point: translate tool input to upstream API request.
        throw new UnsupportedOperationException(
                "TODO implement upstream HTTP call for operationId: " + operationId);
    }
}
