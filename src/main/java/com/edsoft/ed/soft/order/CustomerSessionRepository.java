package com.edsoft.ed.soft.order;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface CustomerSessionRepository extends JpaRepository<CustomerSession, Long> {
    Optional<CustomerSession> findByTokenHashAndRevokedAtIsNull(String tokenHash);
}
