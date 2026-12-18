package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Medicine;
import com.tahelaev.tahelaev.repository.MedicineRepository;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A real {@link MedicineCatalogue} reading from an in-memory map, for unit tests. */
final class TestCatalogues {

    private TestCatalogues() { }

    @SuppressWarnings("unchecked")
    static MedicineCatalogue backedBy(Map<String, Medicine> medicines) {
        MedicineRepository repository = mock(MedicineRepository.class);
        when(repository.findByNameIn(any())).thenAnswer(call -> {
            Collection<String> names = call.getArgument(0);
            return names.stream().distinct().map(medicines::get).filter(Objects::nonNull).toList();
        });
        when(repository.findAllByOrderByNameAsc()).thenAnswer(call -> List.copyOf(medicines.values()));
        return new MedicineCatalogue(repository);
    }

    static Medicine medicine(String name, float value, float weight, boolean tempSensitive) {
        return Medicine.builder().name(name).value(value).iva(0).weight(weight)
                .isTempSensitive(tempSensitive).temp(tempSensitive ? 4f : null).build();
    }
}
