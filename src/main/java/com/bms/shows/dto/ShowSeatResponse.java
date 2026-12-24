package com.bms.shows.dto;

import com.bms.shows.enums.SeatCategory;
import com.bms.shows.enums.SeatStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Builder
public record ShowSeatResponse(
        String seatNumber,
        SeatCategory category,
        SeatStatus status,
        BigDecimal price,
        Long lockedBy,
        OffsetDateTime lockExpiresAt
) {
}
