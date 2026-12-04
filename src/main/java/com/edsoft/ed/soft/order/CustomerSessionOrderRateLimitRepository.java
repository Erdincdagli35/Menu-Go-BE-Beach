package com.edsoft.ed.soft.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CustomerSessionOrderRateLimitRepository
        extends JpaRepository<CustomerSessionOrderRateLimit, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select quota from CustomerSessionOrderRateLimit quota where quota.customerSessionId = :sessionId")
    Optional<CustomerSessionOrderRateLimit> findForUpdate(@Param("sessionId") Long sessionId);
}
