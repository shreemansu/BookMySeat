package com.bms.shows.model;

import com.bms.shows.enums.SeatCategory;
import com.bms.shows.enums.SeatStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record ShowSeat(
        Long id,
        Long showId,
        String seatNumber,
        SeatCategory seatCategory,
        SeatStatus seatStatus,
        BigDecimal price,
        Long lockedBy,
        OffsetDateTime lockExpiresAt
) {
}
