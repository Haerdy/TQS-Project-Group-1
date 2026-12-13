package com.tahelaev.tahelaev.domain;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "fleets")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Fleet {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @Column(name = "fleet_name", nullable = false, unique = true)
    private String fleetName;

    /**
     * Where the hospital's robots collect orders (its pharmacy). Set by the Platform Admin on
     * onboarding (US01) and never taken from an order request, so an End User cannot redirect pickups.
     */
    @Column(name = "pickup_address")
    private String pickupAddress;

    /** Coordinates of the pickup point, so dispatch can send the closest robot (US09). */
    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "latitude", column = @Column(name = "pickup_latitude")),
            @AttributeOverride(name = "longitude", column = @Column(name = "pickup_longitude"))
    })
    private Location pickupLocation;

    /** The pickup point for new orders; hospitals onboarded before the field existed fall back to their name. */
    public String effectivePickupAddress() {
        return pickupAddress == null || pickupAddress.isBlank() ? fleetName : pickupAddress;
    }

    @Column(name = "no_of_robots", nullable = false)
    @Builder.Default
    private int noOfRobots = 0;

    @Column(name = "no_of_active_robots", nullable = false)
    @Builder.Default
    private int noOfActiveRobots = 0;

    @OneToOne(cascade = CascadeType.ALL)
    @JoinColumn(name = "system_admin_id")
    private SystemAdmin systemAdmin;

    @ManyToOne
    @JoinColumn(name = "platform_manager_id")
    private PlatformManager platformManager;

    @OneToOne(mappedBy = "fleet", cascade = CascadeType.ALL)
    private InstancePricePolicy instancePricePolicy;

    @OneToMany(mappedBy = "fleet", cascade = CascadeType.ALL)
    @Builder.Default
    private List<Robot> robots = new ArrayList<>();

    @OneToMany(mappedBy = "fleet", cascade = CascadeType.ALL)
    @Builder.Default
    private List<EndUser> endUsers = new ArrayList<>();

    @OneToMany(mappedBy = "fleet", cascade = CascadeType.ALL)
    @Builder.Default
    private List<Parcel> parcels = new ArrayList<>();

    @OneToMany(mappedBy = "fleet", cascade = CascadeType.ALL)
    @Builder.Default
    private List<Alert> alerts = new ArrayList<>();
}
