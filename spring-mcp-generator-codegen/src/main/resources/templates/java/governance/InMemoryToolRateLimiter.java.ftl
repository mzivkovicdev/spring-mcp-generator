package ${basePackage}.governance;

import java.util.concurrent.ConcurrentHashMap;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

@ConditionalOnMissingBean(ToolRateLimiter.class)
@Component
public class InMemoryToolRateLimiter implements ToolRateLimiter {

    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    @Override
    public ToolRateLimitDecision evaluate(ToolRateLimitRequest request) {
        Integer requestsPerMinute = request.requestsPerMinute();
        if (requestsPerMinute == null) {
            return ToolRateLimitDecision.allow(
                    "No rate-limit configured for tool '" + request.registration().name() + "'."
            );
        }

        long currentWindowMinute = request.timestamp().toEpochMilli() / 60_000L;
        String key = request.registration().name() + ":" + request.subject();

        try {
            WindowCounter updated = counters.compute(key, (ignored, current) -> {
                if (current == null || current.windowMinute() != currentWindowMinute) {
                    return new WindowCounter(currentWindowMinute, 1);
                }

                int nextCount = current.count() + 1;
                if (nextCount > requestsPerMinute) {
                    throw new RateLimitExceededSignal(
                            "Subject '" + request.subject()
                                    + "' exceeded " + requestsPerMinute
                                    + " requests/minute for tool '" + request.registration().name() + "'."
                    );
                }
                return new WindowCounter(currentWindowMinute, nextCount);
            });

            return ToolRateLimitDecision.allow(
                    "Allowed " + updated.count() + "/" + requestsPerMinute
                            + " requests in current minute window for subject '" + request.subject() + "'."
            );
        } catch (RateLimitExceededSignal signal) {
            return ToolRateLimitDecision.deny(signal.getMessage());
        }
    }

    private static final class RateLimitExceededSignal extends RuntimeException {
        private RateLimitExceededSignal(String message) {
            super(message);
        }

        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }
    }

    private record WindowCounter(long windowMinute, int count) {
    }
}
