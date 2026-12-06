package com.sensa.usermanagementservice.data.entity;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

@Table(name = "user_location_data")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UserLocationDataEntity {

    @Id
    private Long userEntityId;

    private String country;

    private String city;

    private String street;

    private String homeNumber;

    private Double latitude;

    private Double longitude;

    /**
     * One of PENDING / OK / FAILED. The PostGIS {@code location} column is
     * maintained through SQL (ST_MakePoint) and is intentionally not mapped
     * to this R2DBC entity.
     */
    private String geocodeStatus;

    private LocalDateTime geocodedAt;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    private LocalDateTime updatedAt;
}
