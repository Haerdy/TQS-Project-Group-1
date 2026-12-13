package com.tahelaev.tahelaev.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * A medicine End Users can order (US06). Price, VAT, weight and cold-chain needs live here, on the
 * server, so an order request can only say which medicines it wants and how many (US07, BR3, BR4, BR7).
 */
@Entity
@Table(name = "medicines")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Medicine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @Column(name = "name", nullable = false, unique = true)
    private String name;

    @Column(name = "value", nullable = false)
    private float value;

    @Column(name = "iva", nullable = false)
    private float iva;

    @Column(name = "weight", nullable = false)
    private float weight;

    @Column(name = "is_temp_sensitive", nullable = false)
    private boolean isTempSensitive;

    @Column(name = "temp")
    private Float temp;
}
