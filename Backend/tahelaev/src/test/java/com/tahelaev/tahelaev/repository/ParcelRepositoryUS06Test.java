package com.tahelaev.tahelaev.repository;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.tahelaev.tahelaev.domain.EndUser;
import com.tahelaev.tahelaev.domain.Fleet;
import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.enums.Size;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
// Use the H2 settings from src/test/resources (NON_KEYWORDS=VALUE is needed for the items table).
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ParcelRepositoryUS06Test {

    @Autowired
    private TestEntityManager entityManager;
    @Autowired
    private ParcelRepository parcelRepository;

    @Test
    @Requirement("TG-13")
    void orderLists_areNewestFirstWithItemsLoadedAndOnlyForTheirOwner() {
        Fleet fleet = entityManager.persist(Fleet.builder().fleetName("Hospital Alfa").build());
        EndUser ana = entityManager.persist(EndUser.builder()
                .name("Ana").email("ana@alfa.test").password("secret").fleet(fleet).build());
        EndUser rui = entityManager.persist(EndUser.builder()
                .name("Rui").email("rui@alfa.test").password("secret").fleet(fleet).build());

        Parcel older = entityManager.persist(parcel(fleet, ana, false, LocalDateTime.of(2026, 12, 3, 10, 0)));
        Parcel newerUrgent = entityManager.persist(parcel(fleet, ana, true, LocalDateTime.of(2026, 12, 3, 10, 5)));
        entityManager.persist(parcel(fleet, rui, false, LocalDateTime.of(2026, 12, 3, 10, 2)));
        entityManager.flush();
        entityManager.clear();

        List<Parcel> anasOrders = parcelRepository.findByEndUserIdOrderByCreatedAtDesc(ana.getId());
        List<Parcel> fleetOrders = parcelRepository.findByFleetIdOrderByCreatedAtDesc(fleet.getId());

        assertThat(anasOrders).extracting(Parcel::getId).containsExactly(newerUrgent.getId(), older.getId());
        assertThat(anasOrders.get(0).isUrgent()).isTrue();
        assertThat(Hibernate.isInitialized(anasOrders.get(0).getItems())).isTrue();
        assertThat(anasOrders.get(0).getItems()).hasSize(1);
        assertThat(fleetOrders).hasSize(3);
    }

    private static Parcel parcel(Fleet fleet, EndUser owner, boolean urgent, LocalDateTime createdAt) {
        Parcel parcel = Parcel.builder()
                .trackingCode("TL-" + UUID.randomUUID())
                .pickupCode("123456")
                .size(Size.M)
                .weight(0.1f)
                .pickupAddress("Main Pharmacy")
                .deliveryAddress("Rua das Flores 10, Aveiro")
                .isUrgent(urgent)
                .createdAt(createdAt)
                .fleet(fleet)
                .endUser(owner)
                .build();
        Item item = Item.builder().name("Paracetamol 500 mg").value(3.50f).weight(0.1f).parcel(parcel).build();
        parcel.getItems().add(item);
        return parcel;
    }
}
