package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;

@Service
public class LocationService {
    private final VenueLocationRepository locations;
    private final LocationQrTokenRepository tokens;
    public LocationService(VenueLocationRepository locations, LocationQrTokenRepository tokens) {
        this.locations = locations; this.tokens = tokens;
    }

    @Transactional(readOnly = true)
    public OrderDtos.LocationResponse resolve(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 128)
            throw new OrderException(HttpStatus.NOT_FOUND, "Location QR is invalid");
        LocationQrToken token = tokens.findByTokenHashAndActiveTrueAndRevokedAtIsNull(OrderTokenSupport.hash(rawToken))
                .orElseThrow(() -> new OrderException(HttpStatus.NOT_FOUND, "Location QR is invalid or revoked"));
        VenueLocation location = token.getLocation();
        if (!location.isActive()) throw new OrderException(HttpStatus.NOT_FOUND, "Location is inactive");
        return new OrderDtos.LocationResponse(location.getId(), location.getDisplayName(), location.getLocationType());
    }

    @Transactional(readOnly = true)
    public List<OrderDtos.LocationResponse> listActive() {
        return locations.findAll().stream().filter(VenueLocation::isActive)
                .map(l -> new OrderDtos.LocationResponse(l.getId(), l.getDisplayName(), l.getLocationType())).toList();
    }

    @Transactional(readOnly = true)
    public List<OrderDtos.LocationResponse> list() {
        return locations.findAll().stream().map(l -> new OrderDtos.LocationResponse(l.getId(), l.getDisplayName(), l.getLocationType())).toList();
    }

    @Transactional
    public OrderDtos.LocationCreatedResponse create(String displayName, String type) {
        if (displayName == null || displayName.isBlank() || displayName.trim().length() > 80)
            throw new OrderException(HttpStatus.BAD_REQUEST, "displayName is required and must be at most 80 characters");
        String normalizedType = type == null || type.isBlank() ? "UMBRELLA" : type.trim().toUpperCase();
        if (!List.of("UMBRELLA", "TABLE", "SUNBED", "CABANA").contains(normalizedType))
            throw new OrderException(HttpStatus.BAD_REQUEST, "Unsupported location type");
        VenueLocation location = new VenueLocation();
        location.setDisplayName(displayName.trim());
        location.setLocationType(normalizedType);
        location.setActive(true);
        location.setCreatedAt(Instant.now());
        locations.save(location);
        return rotate(location);
    }

    @Transactional
    public OrderDtos.LocationCreatedResponse rotate(Long id) {
        VenueLocation location = locations.findById(id)
                .orElseThrow(() -> new OrderException(HttpStatus.NOT_FOUND, "Location not found"));
        if (!location.isActive()) throw new OrderException(HttpStatus.CONFLICT, "Inactive location cannot receive a QR token");
        return rotate(location);
    }

    private OrderDtos.LocationCreatedResponse rotate(VenueLocation location) {
        tokens.findAll().stream().filter(t -> t.getLocation().getId().equals(location.getId()) && t.isActive()).forEach(t -> {
            t.setActive(false); t.setRevokedAt(Instant.now());
        });
        String raw = OrderTokenSupport.newToken();
        LocationQrToken token = new LocationQrToken();
        token.setLocation(location); token.setTokenHash(OrderTokenSupport.hash(raw));
        token.setActive(true); token.setCreatedAt(Instant.now());
        tokens.save(token);
        return new OrderDtos.LocationCreatedResponse(location.getId(), location.getDisplayName(), location.getLocationType(), raw);
    }

    @Transactional
    public void deactivate(Long id) {
        VenueLocation location = locations.findById(id)
                .orElseThrow(() -> new OrderException(HttpStatus.NOT_FOUND, "Location not found"));
        location.setActive(false);
        tokens.findAll().stream().filter(t -> t.getLocation().getId().equals(id) && t.isActive()).forEach(t -> {
            t.setActive(false); t.setRevokedAt(Instant.now());
        });
    }
}
