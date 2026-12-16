package com.tahelaev.tahelaev.config;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.repository.FleetRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DemoHospitalLocationsTest {

    private static final UUID AVEIRO = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID COIMBRA = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final String AVEIRO_PHARMACY = "Farmácia Hospitalar Central Aveiro";
    private static final Location AVEIRO_PHARMACY_LOCATION = new Location(40.6340, -8.6560);

    private final FleetRepository fleets = mock(FleetRepository.class);

    private Fleet aveiro(String pickupAddress, Location pickupLocation) {
        Fleet aveiro = Fleet.builder().id(AVEIRO).fleetName("Hospital Central de Aveiro")
                .pickupAddress(pickupAddress).pickupLocation(pickupLocation).build();
        when(fleets.findById(AVEIRO)).thenReturn(Optional.of(aveiro));
        when(fleets.findById(COIMBRA)).thenReturn(Optional.empty());
        return aveiro;
    }

    @Test
    void givesDemoHospitalsWithoutCoordinatesTheirPickupPoint() {
        Fleet aveiro = aveiro(AVEIRO_PHARMACY, null);

        new DemoHospitalLocations(fleets).run(null);

        assertThat(aveiro.getPickupAddress()).isEqualTo(AVEIRO_PHARMACY);
        assertThat(aveiro.getPickupLocation()).isEqualTo(AVEIRO_PHARMACY_LOCATION);
        verify(fleets).save(aveiro);
    }

    /** A database from before hospitals had a pharmacy: orders were handed over at the hospital's name (US06). */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void givesDemoHospitalsWithoutAPharmacyTheirPharmacy(String pickupAddress) {
        Fleet aveiro = aveiro(pickupAddress, null);

        new DemoHospitalLocations(fleets).run(null);

        assertThat(aveiro.getPickupAddress()).isEqualTo(AVEIRO_PHARMACY);
        assertThat(aveiro.getPickupLocation()).isEqualTo(AVEIRO_PHARMACY_LOCATION);
        verify(fleets).save(aveiro);
    }

    /** Coordinates found without a pharmacy were geocoded from the hospital's name, so they are not the pharmacy's. */
    @Test
    void replacesCoordinatesFoundWhileTheHospitalHadNoPharmacy() {
        Fleet aveiro = aveiro(null, new Location(40.64, -8.65));

        new DemoHospitalLocations(fleets).run(null);

        assertThat(aveiro.getPickupAddress()).isEqualTo(AVEIRO_PHARMACY);
        assertThat(aveiro.getPickupLocation()).isEqualTo(AVEIRO_PHARMACY_LOCATION);
        verify(fleets).save(aveiro);
    }

    @Test
    void leavesHospitalsThatAlreadyHaveAPickupPointAlone() {
        Location own = new Location(40.0, -8.0);
        Fleet aveiro = aveiro("Farmácia do Hospital", own);

        new DemoHospitalLocations(fleets).run(null);

        assertThat(aveiro.getPickupAddress()).isEqualTo("Farmácia do Hospital");
        assertThat(aveiro.getPickupLocation()).isSameAs(own);
        verify(fleets, never()).save(any());
    }
}
