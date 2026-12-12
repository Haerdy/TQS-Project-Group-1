package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Medicine;
import com.tahelaev.tahelaev.dto.ItemCreateDto;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MedicineCatalogueTest {

    private final Map<String, Medicine> medicines = new HashMap<>(Map.of(
            "Insulin pen", TestCatalogues.medicine("Insulin pen", 25f, 0.2f, true),
            "Paracetamol 500 mg", TestCatalogues.medicine("Paracetamol 500 mg", 3.5f, 0.1f, false)));
    private final MedicineCatalogue catalogue = TestCatalogues.backedBy(medicines);

    @Test
    void toItems_takesPriceWeightAndColdChainFromTheCatalogue() {
        List<Item> items = catalogue.toItems(List.of(
                ItemCreateDto.builder().name("Insulin pen").quantity(2).build(),
                ItemCreateDto.builder().name("Paracetamol 500 mg").build()));

        assertThat(items).hasSize(2);
        assertThat(items.get(0).getValue()).isEqualTo(25f);
        assertThat(items.get(0).getWeight()).isEqualTo(0.2f);
        assertThat(items.get(0).isTempSensitive()).isTrue();
        assertThat(items.get(0).getTemp()).isEqualTo(4f);
        assertThat(items.get(0).getQuantity()).isEqualTo(2);
        assertThat(items.get(1).getQuantity()).isEqualTo(1);
        assertThat(items.get(1).isTempSensitive()).isFalse();
    }

    @Test
    void toItems_rejectsAMedicineThatIsNotInTheCatalogue() {
        List<ItemCreateDto> lines = List.of(ItemCreateDto.builder().name("Homemade remedy").build());

        assertThatThrownBy(() -> catalogue.toItems(lines))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("Unknown medicine: Homemade remedy");
    }

    @Test
    void findAll_listsTheCatalogue() {
        assertThat(catalogue.findAll()).extracting("name")
                .containsExactlyInAnyOrder("Insulin pen", "Paracetamol 500 mg");
    }
}
