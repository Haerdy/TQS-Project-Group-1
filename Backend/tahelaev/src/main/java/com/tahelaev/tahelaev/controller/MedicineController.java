package com.tahelaev.tahelaev.controller;

import com.tahelaev.tahelaev.dto.MedicineDto;
import com.tahelaev.tahelaev.service.MedicineCatalogue;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The medicine catalogue End Users pick from when building an order (US06). */
@RestController
@RequestMapping("/api/medicines")
@RequiredArgsConstructor
public class MedicineController {

    private final MedicineCatalogue medicineCatalogue;

    @GetMapping
    public List<MedicineDto> getCatalogue() {
        return medicineCatalogue.findAll();
    }
}
