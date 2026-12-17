package com.tahelaev.tahelaev;

import com.tahelaev.tahelaev.domain.Medicine;
import com.tahelaev.tahelaev.repository.MedicineRepository;

/** Puts a medicine in the server-side catalogue for integration and acceptance tests. */
public final class CatalogueFixture {

    private CatalogueFixture() { }

    /** Creates the medicine, or updates it when another test already added one with that name. */
    public static Medicine put(MedicineRepository repository, String name, double value, double weightKg,
                               boolean tempSensitive) {
        Medicine medicine = repository.findByName(name).orElseGet(() -> Medicine.builder().name(name).build());
        medicine.setValue((float) value);
        medicine.setIva(0);
        medicine.setWeight((float) weightKg);
        medicine.setTempSensitive(tempSensitive);
        medicine.setTemp(tempSensitive ? 4f : null);
        return repository.save(medicine);
    }
}
