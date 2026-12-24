package com.bms.booking.controller;

import com.bms.booking.dto.BookSeatsRequest;
import com.bms.booking.dto.BookingSeatsResponse;
import com.bms.booking.dto.TicketBillResponse;
import com.bms.booking.service.BookingService;
import com.bms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v3/bms/booking")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping("/hold")
    public ResponseEntity<ApiResponse<BookingSeatsResponse>> holdSeatsController(@RequestBody @Valid BookSeatsRequest request){
        BookingSeatsResponse response=bookingService.holdSeats(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(HttpStatus.CREATED,response));
    }

    @PostMapping("/{bookingId}/confirm")
    public ResponseEntity<ApiResponse<TicketBillResponse>> confirmBookingController(@PathVariable Long bookingId){
        TicketBillResponse response=bookingService.confirmBooking(bookingId);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK,response));
    }

    @PostMapping("/{bookingId}/cancel")
    public ResponseEntity<ApiResponse<String>> cancelBookingController(@PathVariable Long bookingId){
        String response=bookingService.cancelBooking(bookingId);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK,response));
    }

    @GetMapping("/{bookingId}/bill")
    public ResponseEntity<ApiResponse<TicketBillResponse>> getTicketBillController(@PathVariable Long bookingId){
        TicketBillResponse response=bookingService.getBookingBill(bookingId);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK,response));
    }
}
