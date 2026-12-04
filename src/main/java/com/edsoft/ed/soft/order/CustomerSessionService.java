package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Turns a verified umbrella QR token into a customer session, and resolves a session token back to its umbrella.
 * The QR token, the session token and the order tracking token are three distinct capabilities.
 */
@Service
public class CustomerSessionService {
    static final int MAX_TOKEN_LENGTH = 128;
    static final Duration MAX_SESSION_LIFETIME = Duration.ofHours(24);

    private final LocationQrTokenRepository qrTokens;
    private final CustomerSessionRepository sessions;
    private final CustomerSessionOrderRateLimitRepository rateLimits;

    public CustomerSessionService(LocationQrTokenRepository qrTokens, CustomerSessionRepository sessions,
            CustomerSessionOrderRateLimitRepository rateLimits) {
        this.qrTokens = qrTokens;
        this.sessions = sessions;
        this.rateLimits = rateLimits;
    }

    @Transactional
    public OrderDtos.CustomerSessionResponse create(String rawQrToken) {
        if (rawQrToken == null || rawQrToken.isBlank() || rawQrToken.length() > MAX_TOKEN_LENGTH) {
            throw new OrderException(HttpStatus.NOT_FOUND, "Location QR is invalid or revoked");
        }
        LocationQrToken qr = qrTokens.findByTokenHashAndActiveTrueAndRevokedAtIsNull(OrderTokenSupport.hash(rawQrToken))
                .orElseThrow(() -> new OrderException(HttpStatus.NOT_FOUND, "Location QR is invalid or revoked"));
        if (!qr.getLocation().isActive()) {
            throw new OrderException(HttpStatus.NOT_FOUND, "Location QR is invalid or revoked");
        }
        Instant now = Instant.now();
        String raw = OrderTokenSupport.newToken();
        CustomerSession session = new CustomerSession();
        session.setLocation(qr.getLocation());
        session.setQrToken(qr);
        session.setTokenHash(OrderTokenSupport.hash(raw));
        session.setCreatedAt(now);
        session.setLastSeenAt(now);
        session.setExpiresAt(now.plus(MAX_SESSION_LIFETIME));
        CustomerSession saved = sessions.save(session);
        // Every session gets its quota row at creation; V10 backfills sessions that already existed.
        rateLimits.save(new CustomerSessionOrderRateLimit(saved.getId(), now, 0));
        VenueLocation l = qr.getLocation();
        return new OrderDtos.CustomerSessionResponse(raw, new OrderDtos.LocationResponse(l.getId(), l.getDisplayName(), l.getLocationType()));
    }

    /**
     * Resolves a session only while it is within its fixed 24-hour lifetime. Activity updates last_seen_at
     * for audit/telemetry but never extends expires_at. QR rotation/revocation and location deactivation
     * continue to invalidate the session immediately.
     */
    @Transactional
    public CustomerSession requireActive(String rawSessionToken) {
        OrderException invalid = new OrderException(HttpStatus.UNAUTHORIZED, "Customer session is missing, expired or revoked");
        if (rawSessionToken == null || rawSessionToken.isBlank() || rawSessionToken.length() > MAX_TOKEN_LENGTH) {
            throw invalid;
        }
        CustomerSession s = sessions.findByTokenHashAndRevokedAtIsNull(OrderTokenSupport.hash(rawSessionToken)).orElseThrow(() -> invalid);
        Instant now = Instant.now();
        LocationQrToken qr = s.getQrToken();
        if (s.getExpiresAt() == null || !s.getExpiresAt().isAfter(now)
                || !qr.isActive() || qr.getRevokedAt() != null || !s.getLocation().isActive()) {
            throw invalid;
        }
        s.setLastSeenAt(now);
        return s;
    }
}
