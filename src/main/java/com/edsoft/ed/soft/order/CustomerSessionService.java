package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Turns a verified umbrella QR token into a customer session, and resolves a session token back to its umbrella.
 * The QR token, the session token and the order tracking token are three distinct capabilities.
 */
@Service
public class CustomerSessionService {
    static final int MAX_TOKEN_LENGTH = 128;

    private final LocationQrTokenRepository qrTokens;
    private final CustomerSessionRepository sessions;

    public CustomerSessionService(LocationQrTokenRepository qrTokens, CustomerSessionRepository sessions) {
        this.qrTokens = qrTokens;
        this.sessions = sessions;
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
        sessions.save(session);
        VenueLocation l = qr.getLocation();
        return new OrderDtos.CustomerSessionResponse(raw, new OrderDtos.LocationResponse(l.getId(), l.getDisplayName(), l.getLocationType()));
    }

    /**
     * Resolves an active session. It stops working as soon as it is revoked, its QR token is rotated or revoked, or its
     * location is deactivated. Always 401 with one generic message so callers cannot probe which condition failed.
     */
    @Transactional
    public CustomerSession requireActive(String rawSessionToken) {
        OrderException invalid = new OrderException(HttpStatus.UNAUTHORIZED, "Customer session is missing, expired or revoked");
        if (rawSessionToken == null || rawSessionToken.isBlank() || rawSessionToken.length() > MAX_TOKEN_LENGTH) {
            throw invalid;
        }
        CustomerSession s = sessions.findByTokenHashAndRevokedAtIsNull(OrderTokenSupport.hash(rawSessionToken)).orElseThrow(() -> invalid);
        LocationQrToken qr = s.getQrToken();
        if (!qr.isActive() || qr.getRevokedAt() != null || !s.getLocation().isActive()) {
            throw invalid;
        }
        s.setLastSeenAt(Instant.now());
        return s;
    }
}
