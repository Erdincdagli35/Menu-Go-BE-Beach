package com.edsoft.ed.soft.order;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface LocationQrTokenRepository extends JpaRepository<LocationQrToken, Long> {
    Optional<LocationQrToken> findByTokenHashAndActiveTrueAndRevokedAtIsNull(String tokenHash);
}
