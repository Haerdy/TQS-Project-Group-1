package com.tahelaev.tahelaev.config;

import com.tahelaev.tahelaev.domain.Medicine;
import com.tahelaev.tahelaev.repository.MedicineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Fills an empty medicine catalogue on start-up. docker/init.sql only runs on a fresh database, so
 * this also covers databases created before the catalogue moved to the server.
 */
@Component
@RequiredArgsConstructor
public class MedicineCatalogueSeeder implements ApplicationRunner {

    static final List<Medicine> DEFAULT_CATALOGUE = List.of(
            medicine("Insulina Glargina 100 UI/ml", 35.5f, 6, 0.15f, 4f),
            medicine("Insulina Asparte Caneta", 42.0f, 6, 0.2f, 4f),
            medicine("Vacina Antigripal Tetravalente", 16.5f, 6, 0.1f, 5f),
            medicine("Ibuprofeno 400 mg (20 comp)", 4.5f, 6, 0.08f, null),
            medicine("Paracetamol 500 mg (20 comp)", 3.2f, 6, 0.07f, null),
            medicine("Amoxicilina 500 mg (16 cáps)", 6.8f, 6, 0.1f, null),
            medicine("Omeprazol 20 mg (28 cáps)", 5.1f, 6, 0.06f, null),
            medicine("Soro Fisiológico 0.9% 500ml", 1.95f, 6, 0.52f, null),
            medicine("Termômetro Digital Clínico", 9.9f, 23, 0.08f, null),
            medicine("Antialérgico Cetirizina 10mg", 6.1f, 6, 0.05f, null));

    private final MedicineRepository medicineRepository;

    @Override
    public void run(ApplicationArguments args) {
        if (medicineRepository.count() > 0) return;
        medicineRepository.saveAll(DEFAULT_CATALOGUE.stream().map(MedicineCatalogueSeeder::copy).toList());
    }

    private static Medicine medicine(String name, float value, float iva, float weight, Float temp) {
        return Medicine.builder().name(name).value(value).iva(iva).weight(weight)
                .isTempSensitive(temp != null).temp(temp).build();
    }

    private static Medicine copy(Medicine m) {
        return medicine(m.getName(), m.getValue(), m.getIva(), m.getWeight(), m.getTemp());
    }
}
