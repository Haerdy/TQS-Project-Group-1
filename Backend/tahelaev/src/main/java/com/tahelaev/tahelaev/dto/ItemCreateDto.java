package com.tahelaev.tahelaev.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One line of an order or price preview: which catalogue medicine and how many. Price, weight and
 * refrigeration come from the server's catalogue; any such fields sent by a client are ignored.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class ItemCreateDto {

    @NotBlank(message = "Item name is required")
    private String name;

    /** Number of units of this medicine; treated as 1 when omitted. */
    @Positive(message = "Quantity must be at least 1")
    private Integer quantity;
}
