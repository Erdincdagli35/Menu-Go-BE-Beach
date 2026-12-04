package com.edsoft.ed.soft.order;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Service
public class OrderRateLimitService {
    private final CustomerSessionOrderRateLimitRepository quotas;
    private final int maxRequests;
    private final Duration window;

    public OrderRateLimitService(CustomerSessionOrderRateLimitRepository quotas,
            @Value("${app.orders.rate-limit.max-requests:20}") int maxRequests,
            @Value("${app.orders.rate-limit.window-seconds:60}") long windowSeconds) {
        if (maxRequests < 1 || windowSeconds < 1) {
            throw new IllegalArgumentException("Order rate-limit settings must be positive");
        }
        this.quotas = quotas;
        this.maxRequests = maxRequests;
        this.window = Duration.ofSeconds(windowSeconds);
    }

    /**
     * A separate transaction commits the quota even if subsequent order validation or persistence fails.
     * PESSIMISTIC_WRITE serializes requests for the same session across all application instances.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void consume(Long customerSessionId) {
        CustomerSessionOrderRateLimit quota = quotas.findForUpdate(customerSessionId)
                .orElseThrow(() -> new IllegalStateException(
                        "Order rate-limit bucket is missing for customer session " + customerSessionId));
        Instant now = Instant.now();
        Instant windowEnd = quota.getWindowStartedAt().plus(window);
        if (!windowEnd.isAfter(now)) {
            quota.setWindowStartedAt(now);
            quota.setRequestCount(1);
            return;
        }
        if (quota.getRequestCount() >= maxRequests) {
            Duration remaining = Duration.between(now, windowEnd);
            long retryAfter = Math.max(1, remaining.toSeconds() + (remaining.toMillis() % 1000 == 0 ? 0 : 1));
            throw new OrderException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many orders from this customer session. Please wait before trying again.",
                    retryAfter);
        }
        quota.setRequestCount(quota.getRequestCount() + 1);
    }
}
