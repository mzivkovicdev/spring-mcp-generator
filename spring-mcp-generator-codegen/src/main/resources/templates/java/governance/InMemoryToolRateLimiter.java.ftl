package ${basePackage}.governance;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import ${basePackage}.config.ToolRegistration;

@Component
public class InMemoryToolRateLimiter implements ToolRateLimiter {

    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    @Override
    public void checkRateLimit(ToolRegistration registration, Map<String, Object> input) {
        Integer requestsPerMinute = registration.requestsPerMinute();
        if (requestsPerMinute == null) {
            return;
        }

        long currentWindowMinute = System.currentTimeMillis() / 60_000L;
        String subject = resolveSubject(input);
        String key = registration.name() + ":" + subject;

        counters.compute(key, (ignored, current) -> {
            if (current == null || current.windowMinute() != currentWindowMinute) {
                return new WindowCounter(currentWindowMinute, 1);
            }

            int nextCount = current.count() + 1;
            if (nextCount > requestsPerMinute) {
                throw new IllegalStateException("Rate limit exceeded for tool '" + registration.name()
                        + "' (limit " + requestsPerMinute + " requests/minute).");
            }
            return new WindowCounter(currentWindowMinute, nextCount);
        });
    }

    private String resolveSubject(Map<String, Object> input) {
        if (input == null) {
            return "anonymous";
        }
        Object value = input.get("auth.subject");
        if (value == null || String.valueOf(value).isBlank()) {
            return "anonymous";
        }
        return String.valueOf(value);
    }

    private record WindowCounter(long windowMinute, int count) {
    }
}
