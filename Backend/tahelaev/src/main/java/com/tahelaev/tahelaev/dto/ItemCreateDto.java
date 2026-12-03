package com.tahelaev.tahelaev.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ItemCreateDto {

    @NotBlank(message = "Item name is required")
    private String name;

    @Positive(message = "Item value must be positive")
    private float value;

    private float iva;

    @Positive(message = "Item weight must be positive")
    private float weight;

    /** Number of units of this medicine; treated as 1 when omitted. */
    @Positive(message = "Quantity must be at least 1")
    private Integer quantity;

    @JsonProperty("isTempSensitive")
    private boolean isTempSensitive;
    private Float temp;
}
