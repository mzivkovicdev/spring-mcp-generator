package demo;

import org.springframework.stereotype.Service;
import dev.markozivkovic.springmcpgenerator.scannerservice.annotation.McpTool;

@Service
public class OrdersService {

    @McpTool
    public OrderResponse getOrder(String orderId, boolean includeHistory) {
        return new OrderResponse();
    }

    @McpTool
    public OrderResponse createOrder(CreateOrderRequest request) {
        return new OrderResponse();
    }
}

class CreateOrderRequest {
    String customerId;
    Metadata metadata;
}

class Metadata {
    String channel;
}

class OrderResponse {
    String id;
}
