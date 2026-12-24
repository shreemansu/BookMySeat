package com.bms.booking.dto;

import com.bms.booking.enums.BookingStatus;
import com.bms.shows.enums.SeatCategory;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record TicketBillResponse(
        Long bookingId,
        BookingStatus status,
        String customerName,
        String customerEmail,
        String movieName,
        String theatreName,
        String city,
        String screenName,
        OffsetDateTime showStartTime,
        List<SeatBillItem> seats,
        BigDecimal totalAmount,
        OffsetDateTime bookedAt
) {
    public record SeatBillItem(
            String seatNumber,
            SeatCategory category,
            BigDecimal price
    ) {}
}