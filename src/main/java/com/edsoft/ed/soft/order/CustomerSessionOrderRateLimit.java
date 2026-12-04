package com.edsoft.ed.soft.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Shared database-backed order quota for one verified customer session. */
@Entity
@Table(name = "customer_session_order_rate_limits")
public class CustomerSessionOrderRateLimit {
    @Id
    @Column(name = "customer_session_id")
    private Long customerSessionId;

    @Column(name = "window_started_at", nullable = false)
    private Instant windowStartedAt;

    @Column(name = "request_count", nullable = false)
    private int requestCount;

    protected CustomerSessionOrderRateLimit() {}

    public CustomerSessionOrderRateLimit(Long customerSessionId, Instant windowStartedAt, int requestCount) {
        this.customerSessionId = customerSessionId;
        this.windowStartedAt = windowStartedAt;
        this.requestCount = requestCount;
    }

    public Long getCustomerSessionId() { return customerSessionId; }
    public Instant getWindowStartedAt() { return windowStartedAt; }
    public void setWindowStartedAt(Instant windowStartedAt) { this.windowStartedAt = windowStartedAt; }
    public int getRequestCount() { return requestCount; }
    public void setRequestCount(int requestCount) { this.requestCount = requestCount; }
}
