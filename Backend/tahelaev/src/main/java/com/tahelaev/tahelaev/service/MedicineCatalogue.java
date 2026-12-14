package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Item;
import com.tahelaev.tahelaev.domain.Medicine;
import com.tahelaev.tahelaev.dto.ItemCreateDto;
import com.tahelaev.tahelaev.dto.MedicineDto;
import com.tahelaev.tahelaev.exception.BusinessRuleViolationException;
import com.tahelaev.tahelaev.repository.MedicineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The server-side medicine catalogue: the only source of item prices, weights and cold-chain needs. */
@Service
@RequiredArgsConstructor
public class MedicineCatalogue {

    static final String UNKNOWN_MEDICINE = "Unknown medicine: ";

    private final MedicineRepository medicineRepository;

    @Transactional(readOnly = true)
    public List<MedicineDto> findAll() {
        return medicineRepository.findAllByOrderByNameAsc().stream().map(MedicineCatalogue::toDto).toList();
    }

    /** Turns requested lines into order items priced from the catalogue (BR7); unknown names are rejected. */
    @Transactional(readOnly = true)
    public List<Item> toItems(List<ItemCreateDto> lines) {
        Map<String, Medicine> byName = medicineRepository
                .findByNameIn(lines.stream().map(ItemCreateDto::getName).toList()).stream()
                .collect(Collectors.toMap(Medicine::getName, Function.identity()));
        return lines.stream().map(line -> {
            Medicine medicine = byName.get(line.getName());
            if (medicine == null) throw new BusinessRuleViolationException(UNKNOWN_MEDICINE + line.getName());
            return Item.builder()
                    .name(medicine.getName())
                    .value(medicine.getValue())
                    .iva(medicine.getIva())
                    .weight(medicine.getWeight())
                    .quantity(line.getQuantity() == null ? 1 : line.getQuantity())
                    .isTempSensitive(medicine.isTempSensitive())
                    .temp(medicine.getTemp())
                    .build();
        }).toList();
    }

    static MedicineDto toDto(Medicine medicine) {
        return MedicineDto.builder().id(medicine.getId()).name(medicine.getName()).value(medicine.getValue())
                .iva(medicine.getIva()).weight(medicine.getWeight()).isTempSensitive(medicine.isTempSensitive())
                .temp(medicine.getTemp()).build();
    }
}
