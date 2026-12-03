package com.edsoft.ed.soft.order;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** A customer device session created from a verified umbrella QR. Only the SHA-256 of the raw token is stored. */
@Entity
@Table(name = "customer_sessions", indexes = @Index(name = "idx_customer_sessions_location", columnList = "location_id"))
@Getter @Setter
public class CustomerSession {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id", nullable = false)
    private VenueLocation location;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "qr_token_id", nullable = false)
    private LocationQrToken qrToken;
    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    private String tokenHash;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "revoked_at")
    private Instant revokedAt;
}
