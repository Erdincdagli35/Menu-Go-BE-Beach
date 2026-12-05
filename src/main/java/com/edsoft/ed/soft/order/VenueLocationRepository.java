package com.edsoft.ed.soft.order;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VenueLocationRepository extends JpaRepository<VenueLocation, Long> {
    java.util.Optional<VenueLocation> findFirstByDisplayName(String displayName);
}
