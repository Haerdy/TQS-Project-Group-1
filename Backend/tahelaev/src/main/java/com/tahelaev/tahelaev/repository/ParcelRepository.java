package com.tahelaev.tahelaev.repository;

import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ParcelRepository extends JpaRepository<Parcel, Long> {
    Optional<Parcel> findByTrackingCode(String trackingCode);
    List<Parcel> findByFleetId(UUID fleetId);

    @org.springframework.data.jpa.repository.Query(
            "select distinct p.fleet.id from Parcel p where p.status = :status and p.fleet is not null")
    List<UUID> findFleetIdsWithStatus(@org.springframework.data.repository.query.Param("status") ParcelStatus status);
    List<Parcel> findByEndUserId(UUID endUserId);
    List<Parcel> findByFleetIdAndStatus(UUID fleetId, ParcelStatus status);
    List<Parcel> findByFleetIdAndStatusOrderByIsUrgentDescCreatedAtAsc(UUID fleetId, ParcelStatus status);
    List<Parcel> findByFleetIdAndStatusInOrderByIsUrgentDescCreatedAtAsc(UUID fleetId, Collection<ParcelStatus> statuses);
    List<Parcel> findByRobotId(UUID robotId);

    /** Order lists load their items in the same query to avoid N+1 selects (SLO2). */
    @EntityGraph(attributePaths = "items")
    List<Parcel> findByFleetIdOrderByCreatedAtDesc(UUID fleetId);

    @EntityGraph(attributePaths = "items")
    List<Parcel> findByEndUserIdOrderByCreatedAtDesc(UUID endUserId);

    long countByStatus(ParcelStatus status);
}
