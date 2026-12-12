package com.tahelaev.tahelaev.config;

import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.repository.FleetRepository;
import org.junit.jupiter.api.Test;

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

    private final FleetRepository fleets = mock(FleetRepository.class);

    @Test
    void givesDemoHospitalsWithoutCoordinatesTheirPickupPoint() {
        Fleet aveiro = Fleet.builder().id(AVEIRO).fleetName("Hospital Central de Aveiro").build();
        when(fleets.findById(AVEIRO)).thenReturn(Optional.of(aveiro));
        when(fleets.findById(COIMBRA)).thenReturn(Optional.empty());

        new DemoHospitalLocations(fleets).run(null);

        assertThat(aveiro.getPickupLocation()).isEqualTo(new Location(40.6340, -8.6560));
        verify(fleets).save(aveiro);
    }

    @Test
    void leavesHospitalsThatAlreadyHaveCoordinatesAlone() {
        Location own = new Location(40.0, -8.0);
        Fleet aveiro = Fleet.builder().id(AVEIRO).fleetName("Hospital Central de Aveiro").pickupLocation(own).build();
        when(fleets.findById(AVEIRO)).thenReturn(Optional.of(aveiro));
        when(fleets.findById(COIMBRA)).thenReturn(Optional.empty());

        new DemoHospitalLocations(fleets).run(null);

        assertThat(aveiro.getPickupLocation()).isSameAs(own);
        verify(fleets, never()).save(any());
    }
}
