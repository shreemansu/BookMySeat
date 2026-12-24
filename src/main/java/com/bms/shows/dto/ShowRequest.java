package com.bms.shows.dto;

import com.bms.shows.enums.SeatCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record ShowRequest(
        @NotBlank(message = "Movie name can't be empty")
        String movieName,
        @NotBlank(message = "Theatre name can't be empty")
        String theatreName,
        @NotBlank(message = "City name can't be empty")
        String city,
        @NotBlank(message = "Screen time can't be empty")
        String screenName,
        @NotNull(message = "Start time can't be empty")
        OffsetDateTime startTime,
        @NotNull(message = "End time can't be empty")
        OffsetDateTime endTime,
        @NotEmpty(message = "At least one seat tier is required")
        @Valid
        List<SeatTierRequest> seatTiers

) {
        public record SeatTierRequest(
                @NotBlank(message = "Row label can't be empty")
                String rowLabel,
                @Min(value = 1,message = "SeatCount must be greater than 0")
                int seatCount,
                @NotNull(message = "Seat category is required")
                SeatCategory category,
                @NotNull(message = "Price is required")
                @Positive(message = "Price must be positive")
                BigDecimal price
        ){}
}
