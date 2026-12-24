package com.bms.booking.model;

import java.math.BigDecimal;

public record BookingHistory(
        Long bookingId,
        Long showSeatId,
        BigDecimal price
) {
}
