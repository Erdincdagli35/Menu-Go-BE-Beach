package com.edsoft.ed.soft.order;

import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.Optional;

public interface OrderTrackingTokenRepository extends JpaRepository<OrderTrackingToken, Long> {
    Optional<OrderTrackingToken> findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(String tokenHash, Instant now);
}
