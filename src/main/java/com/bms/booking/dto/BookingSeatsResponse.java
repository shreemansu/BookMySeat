package com.bms.booking.dto;

import com.bms.booking.enums.BookingStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

@Builder
public record BookingSeatsResponse(
        Long bookingId,
        BookingStatus status,
        List<String> seatNumbers,
        BigDecimal totalAmount,
        OffsetDateTime expiresAt
        ) {}
