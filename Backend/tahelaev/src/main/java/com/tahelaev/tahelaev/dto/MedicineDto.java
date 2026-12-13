package com.tahelaev.tahelaev.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MedicineDto {
    private UUID id;
    private String name;
    private float value;
    private float iva;
    private float weight;
    @JsonProperty("isTempSensitive")
    private boolean isTempSensitive;
    private Float temp;
}
