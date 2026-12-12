package com.tripsync.trip.dto;

import com.tripsync.trip.entity.TripStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** budget and status are optional: when null the current value is kept. */
public record UpdateTripRequest(

        @NotBlank(message = "Trip title is required")
        @Size(max=150)
        String title,

        @Size(max = 1000)
        String description,

        @NotBlank(message = "Destination is required")
        @Size(max=150)
        String destination,

        @NotNull(message = "Start date is required")
        LocalDate startDate,

        @NotNull(message = "End date is required")
        LocalDate endDate,

        @DecimalMin(value = "0.00", message = "Budget cannot be negative")
        @Digits(integer = 10, fraction = 2)
        BigDecimal budget,

        TripStatus status
) {
}
