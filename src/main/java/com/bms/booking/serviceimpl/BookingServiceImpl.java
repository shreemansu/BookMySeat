package com.bms.booking.serviceimpl;

import com.bms.booking.dto.BookSeatsRequest;
import com.bms.booking.dto.BookingSeatsResponse;
import com.bms.booking.dto.TicketBillResponse;
import com.bms.booking.enums.BookingStatus;
import com.bms.booking.lock.SeatLockManager;
import com.bms.booking.model.Booking;
import com.bms.booking.repository.BookingHistoryRepository;
import com.bms.booking.repository.BookingRepository;
import com.bms.booking.service.BookingService;
import com.bms.shared.exceptions.ConflictException;
import com.bms.shared.exceptions.ResourceNotFoundException;
import com.bms.shows.enums.SeatStatus;
import com.bms.shows.model.ShowSeat;
import com.bms.shows.repository.ShowRepository;
import com.bms.shows.repository.ShowSeatRepository;
import com.bms.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private static final Duration IN_MEMORY_LOCK_WAIT = Duration.ofMillis(150);

    private final BookingRepository bookingRepo;
    private final BookingHistoryRepository bookingHistoryRepo;
    private final ShowSeatRepository showSeatRepo;
    private final ShowRepository showRepo;
    private final UserRepository userRepo;
    private final TransactionTemplate transactionTemplate;
    private final SeatLockManager lockManager;
    @Value("${booking.seat-lock-duration-seconds}") long seatLockDurationSeconds;


    @Override
    public BookingSeatsResponse holdSeats(BookSeatsRequest request) {
        if(!userRepo.existsById(request.userId())){
            throw new ResourceNotFoundException("User not found with id: " + request.userId());
        }
        if (!showRepo.existsById(request.showId())){
            throw new ResourceNotFoundException("Show not found with id: " + request.showId());
        }

        List<String> requestedSeats=request.seatNumbers().stream()
                .map(seat->seat.trim().toUpperCase())
                .sorted()
                .distinct()
                .toList();

        return lockManager.executeWithSeatLocks(
                request.showId(),
                requestedSeats,
                IN_MEMORY_LOCK_WAIT,
                ()->transactionTemplate.execute(status->lockSeatsInDb(request.userId(), request.showId(), requestedSeats))
                );
    }

    @Override
    public TicketBillResponse confirmBooking(Long bookingId) {
        BookingStatus result=transactionTemplate.execute(status ->{
            Booking booking=bookingRepo.findByIdForUpdate(bookingId)
                    .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + bookingId));

            if(booking.status()!=BookingStatus.PENDING){
                throw new ConflictException("Booking cannot be confirmed because status is " + booking.status());
            }

            List<ShowSeat> seats=showSeatRepo.lockSeatsByBookingIdForUpdate(bookingId);
            OffsetDateTime now=OffsetDateTime.now();

            if(now.isAfter(booking.expiresAt())){
                bookingRepo.updateStatusIfPending(bookingId,BookingStatus.EXPIRED);
                showSeatRepo.releaseLockedSeats(bookingId);
                return BookingStatus.EXPIRED;
            }

            int expectedSeats=bookingHistoryRepo.findByBookingId(bookingId).size();
            if(seats.isEmpty() || seats.size()!=expectedSeats){
                throw new ConflictException("Seats for booking " + bookingId + " are no longer held");
            }

            bookingRepo.updateStatusIfPending(bookingId,BookingStatus.CONFIRMED);
            int bookedCount=showSeatRepo.markSeatsBooked(bookingId);
            if(bookedCount!=expectedSeats){
                throw new ConflictException("Failed to confirm all seats for booking " + bookingId);
            }
            return BookingStatus.CONFIRMED;
        });

        if(result==BookingStatus.EXPIRED){
            throw new ConflictException("Booking hold has expired");
        }

        return bookingRepo.findTicketBillById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + bookingId));
    }

    @Transactional(readOnly = true)
    @Override
    public TicketBillResponse getBookingBill(Long bookingId) {
        TicketBillResponse billResponse=bookingRepo.findTicketBillById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + bookingId));

        if(billResponse.status()!=BookingStatus.CONFIRMED){
            throw new ConflictException("Ticket bill is available only for CONFIRMED bookings. Current status: " + billResponse.status());
        }
        return billResponse;
    }

    @Override
    public String cancelBooking(Long bookingId) {
        return transactionTemplate.execute(status -> {
            Booking booking=bookingRepo.findByIdForUpdate(bookingId)
                    .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + bookingId));

            if(booking.status()!=BookingStatus.PENDING){
                throw new ConflictException("Only PENDING bookings can be cancelled. Current status: " + booking.status());
            }

            showSeatRepo.lockSeatsByBookingIdForUpdate(bookingId);
            bookingRepo.updateStatusIfPending(bookingId,BookingStatus.CANCELLED);
            int cancelledSeats=showSeatRepo.releaseLockedSeats(bookingId);
            return "Booking " + bookingId + " cancelled and " + cancelledSeats + " seat(s) released";
        });
    }


    //helpers
    private BookingSeatsResponse lockSeatsInDb(Long userId,Long showId,List<String> requestedSeats){
        List<ShowSeat> lockedSeats=showSeatRepo.lockSeatsBySeatNumbersForUpdateNonBlocking(showId,requestedSeats);

        if(requestedSeats.size()!= lockedSeats.size()){
            Set<String> foundNumbers=lockedSeats.stream()
                    .map(ShowSeat::seatNumber)
                    .collect(Collectors.toSet());
            List<String> missingSeats=requestedSeats.stream()
                    .filter(seat->!foundNumbers.contains(seat))
                    .toList();
            throw new ResourceNotFoundException("Seats not found for show " + showId + ": " + missingSeats);
        }

        OffsetDateTime now=OffsetDateTime.now();
        List<String> unavailableSeats=lockedSeats.stream()
                .filter(seat -> !isBookable(seat,now))
                .map(ShowSeat::seatNumber)
                .toList();

        if(!unavailableSeats.isEmpty()){
            throw new ConflictException("Seats already locked or booked: " + unavailableSeats);
        }

        BigDecimal totalAmount=lockedSeats.stream()
                .map(ShowSeat::price)
                .reduce(BigDecimal.ZERO,BigDecimal::add);

        OffsetDateTime expiresAt=now.plusSeconds(seatLockDurationSeconds);
        Booking booking=bookingRepo.createBooking(userId,showId,totalAmount, BookingStatus.PENDING,expiresAt);

        List<Long> seatIds=lockedSeats.stream().map(ShowSeat::id).toList();
        int updated=showSeatRepo.markSeatsLocked(showId,seatIds,booking.id(),expiresAt);
        if(updated!=seatIds.size()){
            throw new ConflictException("Unable to lock all selected seats concurrently. Please try again.");
        }

        bookingHistoryRepo.batchInsert(booking.id(),lockedSeats);

        List<String> seatNumbers=lockedSeats.stream().map(ShowSeat::seatNumber).toList();
        return BookingSeatsResponse.builder()
                .bookingId(booking.id())
                .status(booking.status())
                .seatNumbers(seatNumbers)
                .totalAmount(totalAmount)
                .expiresAt(expiresAt)
                .build();
    }

    private boolean isBookable(ShowSeat seat, OffsetDateTime now){
        return seat.seatStatus()== SeatStatus.AVAILABLE
                || (seat.seatStatus()==SeatStatus.LOCKED && seat.lockExpiresAt()!=null && seat.lockExpiresAt().isBefore(now));
    }
}