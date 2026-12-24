package com.bms.booking.model;

import com.bms.booking.enums.BookingStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record Booking(
        Long id,
        Long userId,
        Long showId,
        BigDecimal totalAmount,
        BookingStatus status,
        OffsetDateTime expiresAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
