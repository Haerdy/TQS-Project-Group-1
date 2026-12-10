package com.tahelaev.tahelaev.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Audit record created whenever a System Admin manually reassigns an order to a specific robot.
 */
@Entity
@Table(name = "dispatch_override_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DispatchOverrideLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "parcel_id", nullable = false)
    private Parcel parcel;

    @ManyToOne
    @JoinColumn(name = "previous_robot_id")
    private Robot previousRobot;

    @ManyToOne(optional = false)
    @JoinColumn(name = "new_robot_id", nullable = false)
    private Robot newRobot;

    @ManyToOne(optional = false)
    @JoinColumn(name = "performed_by_id", nullable = false)
    private SystemAdmin performedBy;

    @Column(name = "note", nullable = false)
    private String note;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
