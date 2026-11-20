package org.opencast.quarkus.security.database;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Dummy tenant resource. Every tenant database has its own {@code plant} table
 * (docker-testing-setup/db/tenant/01-schema.sql next to the project).
 */
@Entity
@Table(name = "plant")
public class Plant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    public Long id;

    @Column(name = "common_name", nullable = false, length = 100)
    public String commonName;

    @Column(name = "scientific_name", length = 150)
    public String scientificName;

    @Column(name = "family", length = 100)
    public String family;

    @Column(name = "location", length = 100)
    public String location;

    @Column(name = "height_cm")
    public Integer heightCm;

    @Column(name = "watering_interval_days")
    public Integer wateringIntervalDays;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // plain VARCHAR column on every database, no native enum type
    @Column(name = "sunlight", length = 20)
    public Sunlight sunlight;

    @Column(name = "toxic_to_pets", nullable = false)
    public boolean toxicToPets;

    @Column(name = "planted_on")
    public LocalDate plantedOn;
}
