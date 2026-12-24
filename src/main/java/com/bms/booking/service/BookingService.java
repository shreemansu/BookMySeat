package com.bms.booking.service;

import com.bms.booking.dto.BookSeatsRequest;
import com.bms.booking.dto.BookingSeatsResponse;
import com.bms.booking.dto.TicketBillResponse;

public interface BookingService {
    BookingSeatsResponse holdSeats(BookSeatsRequest request);
    TicketBillResponse confirmBooking(Long bookingId);
    TicketBillResponse getBookingBill(Long bookingId);
    String cancelBooking(Long bookingId);
}