package com.bms.booking.scheduler;

import com.bms.booking.enums.BookingStatus;
import com.bms.booking.repository.BookingRepository;
import com.bms.shows.repository.ShowSeatRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

@Component
public class BookingExpirationScheduler {

    private static final int BATCH_SIZE = 100;

    private final BookingRepository bookingRepo;
    private final ShowSeatRepository showSeatRepo;
    private final TransactionTemplate transactionTemplate;

    public BookingExpirationScheduler(
            BookingRepository bookingRepo,
            ShowSeatRepository showSeatRepo,
            TransactionTemplate transactionTemplate
    ) {
        this.bookingRepo = bookingRepo;
        this.showSeatRepo = showSeatRepo;
        this.transactionTemplate = transactionTemplate;
    }

    @Scheduled(fixedDelayString = "${booking.expiration-check-interval-ms:5000}")
    public int releaseExpiredBookings() {
        int totalExpired = 0;
        while (true) {
            Integer processedInBatch = transactionTemplate.execute(status -> {
                List<Long> expiredBookingIds = bookingRepo.findExpiredPendingBookingIdsForUpdate(BATCH_SIZE);
                if (expiredBookingIds.isEmpty()) {
                    return 0;
                }
                for (Long bookingId : expiredBookingIds) {
                    showSeatRepo.lockSeatsByBookingIdForUpdate(bookingId);
                    bookingRepo.updateStatusIfPending(bookingId, BookingStatus.EXPIRED);
                    showSeatRepo.releaseLockedSeats(bookingId);
                }
                return expiredBookingIds.size();
            });

            if (processedInBatch == null || processedInBatch == 0) {
                break;
            }
            totalExpired += processedInBatch;
            if (processedInBatch < BATCH_SIZE) {
                break;
            }
        }
        return totalExpired;
    }
}