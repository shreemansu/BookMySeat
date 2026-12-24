package com.bms.booking;

import com.bms.booking.enums.BookingStatus;
import com.bms.booking.scheduler.BookingExpirationScheduler;
import com.bms.shows.dto.ShowRequest;
import com.bms.shows.enums.SeatCategory;
import com.bms.shows.service.ShowService;
import com.bms.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "booking.expiration-check-interval-ms=600000"
)
class BookingConcurrencyTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ShowService showService;

    @Autowired
    private BookingExpirationScheduler expirationScheduler;

    @Autowired
    private JsonMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    private Long showId;
    private List<Long> userIds;

    @BeforeEach
    void setupData() {
        jdbcTemplate.execute("TRUNCATE TABLE booking_history, show_seats, bookings, shows, users RESTART IDENTITY CASCADE");

        userIds = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            userIds.add(userRepository.createUser("user" + i + "@test.com", "User " + i));
        }

        OffsetDateTime start = OffsetDateTime.now().plusDays(1);
        ShowRequest showRequest = new ShowRequest(
                "Interstellar",
                "PVR Forum",
                "Bengaluru",
                "Screen 1",
                start,
                start.plusHours(3),
                List.of(
                        new ShowRequest.SeatTierRequest("A", 10, SeatCategory.RECLINER, new BigDecimal("450.00")),
                        new ShowRequest.SeatTierRequest("B", 10, SeatCategory.REGULAR, new BigDecimal("180.00")),
                        new ShowRequest.SeatTierRequest("C", 10, SeatCategory.REGULAR, new BigDecimal("180.00"))
                )
        );
        showService.createShowService(showRequest);
        showId = jdbcTemplate.queryForObject("SELECT id FROM shows LIMIT 1", Long.class);
    }

    @Test
    void shouldAllowOnlyOneWinnerWhenOverlappingMultiSeatRequestsRace() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<HttpResponse<String>> f1 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return postHold(userIds.get(0), showId, List.of("A1", "A2"));
            });
            Future<HttpResponse<String>> f2 = executor.submit(() -> {
                ready.countDown();
                start.await();
                return postHold(userIds.get(1), showId, List.of("A2", "A3"));
            });

            ready.await();
            start.countDown();

            HttpResponse<String> r1 = f1.get();
            HttpResponse<String> r2 = f2.get();

            List<Integer> statuses = List.of(r1.statusCode(), r2.statusCode());
            System.out.printf("[TEST overlapping] A1,A2 vs A2,A3 -> statuses=%s%n", statuses);
            assertEquals(1, statuses.stream().filter(s -> s == 201).count());
            assertEquals(1, statuses.stream().filter(s -> s == 409).count());

            Integer lockedSeats = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM show_seats WHERE shows_id = ? AND status = 'LOCKED'",
                    Integer.class,
                    showId
            );
            assertEquals(2, lockedSeats);
            assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class));
        }
    }

    @Test
    void shouldAllowOnlyOneWinnerWhenTwentyVirtualThreadsRaceForSameSeats() throws Exception {
        int threads = 20;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<HttpResponse<String>>> futures = new ArrayList<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < threads; i++) {
                final Long uid = userIds.get(i);
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return postHold(uid, showId, List.of("B2", "B1"));
                }));
            }

            ready.await();
            start.countDown();

            List<Integer> statuses = new ArrayList<>(threads);
            for (Future<HttpResponse<String>> future : futures) {
                statuses.add(future.get().statusCode());
            }

            long winners = statuses.stream().filter(s -> s == 201).count();
            long conflicts = statuses.stream().filter(s -> s == 409).count();
            System.out.printf("[TEST 20-thread race] winners(201)=%d, conflicts(409)=%d, statuses=%s%n",
                    winners, conflicts, statuses);
            assertEquals(1, winners);
            assertEquals(threads - 1, conflicts);
            assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class));
        }
    }

    @Test
    void shouldAllowParallelBookingsForDisjointSeatsInSameShow() throws Exception {
        int threads = 10;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<HttpResponse<String>>> futures = new ArrayList<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < threads; i++) {
                final int idx = i;
                final Long uid = userIds.get(idx);
                final String seat1 = "B" + (idx + 1);
                final String seat2 = "C" + (idx + 1);
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return postHold(uid, showId, List.of(seat1, seat2));
                }));
            }

            ready.await();
            start.countDown();

            for (Future<HttpResponse<String>> future : futures) {
                assertEquals(201, future.get().statusCode());
            }

            Integer lockedSeats = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM show_seats WHERE shows_id = ? AND status = 'LOCKED'",
                    Integer.class,
                    showId
            );
            System.out.printf("[TEST 10-parallel disjoint] lockedSeats=%d%n", lockedSeats);
            assertEquals(20, lockedSeats);
        }
    }

    @Test
    void shouldConfirmBookingReturnTicketBillAndSupportCancel() throws Exception {
        HttpResponse<String> holdRes = postHold(userIds.get(0), showId, List.of("A1", "B1"));
        assertEquals(201, holdRes.statusCode());

        JsonNode holdJson = jsonMapper.readTree(holdRes.body());
        long bookingId = holdJson.get("payload").get("bookingId").asLong();
        assertEquals("PENDING", holdJson.get("payload").get("status").asString());
        assertEquals(0, new BigDecimal("630.00").compareTo(new BigDecimal(holdJson.get("payload").get("totalAmount").asString())));

        HttpResponse<String> confirmRes = postEmpty("/api/v3/bms/booking/" + bookingId + "/confirm");
        assertEquals(200, confirmRes.statusCode());

        JsonNode billPayload = jsonMapper.readTree(confirmRes.body()).get("payload");
        assertEquals("CONFIRMED", billPayload.get("status").asString());
        assertEquals(2, billPayload.get("seats").size());
        assertEquals(0, new BigDecimal("630.00").compareTo(new BigDecimal(billPayload.get("totalAmount").asString())));

        HttpResponse<String> billRes = get("/api/v3/bms/booking/" + bookingId + "/bill");
        assertEquals(200, billRes.statusCode());

        HttpResponse<String> holdToCancelRes = postHold(userIds.get(1), showId, List.of("A2"));
        assertEquals(201, holdToCancelRes.statusCode());
        long cancelBookingId = jsonMapper.readTree(holdToCancelRes.body()).get("payload").get("bookingId").asLong();

        HttpResponse<String> cancelRes = postEmpty("/api/v3/bms/booking/" + cancelBookingId + "/cancel");
        assertEquals(200, cancelRes.statusCode());

        String seatA2Status = jdbcTemplate.queryForObject(
                "SELECT status FROM show_seats WHERE shows_id = ? AND seat_number = 'A2'",
                String.class,
                showId
        );
        assertEquals("AVAILABLE", seatA2Status);
    }

    @Test
    void shouldRejectExpiredConfirmAndAllowReclaimAndSchedulerCleanup() throws Exception {
        HttpResponse<String> holdRes = postHold(userIds.getFirst(), showId, List.of("A4", "A5"));
        assertEquals(201, holdRes.statusCode());
        long expiredBookingId = jsonMapper.readTree(holdRes.body()).get("payload").get("bookingId").asLong();

        jdbcTemplate.update("UPDATE bookings SET expires_at = NOW() - INTERVAL '1 minute' WHERE id = ?", expiredBookingId);
        jdbcTemplate.update("UPDATE show_seats SET lock_expires_at = NOW() - INTERVAL '1 minute' WHERE locked_by = ?", expiredBookingId);

        HttpResponse<String> confirmRes = postEmpty("/api/v3/bms/booking/" + expiredBookingId + "/confirm");
        assertEquals(409, confirmRes.statusCode());

        String statusAfterConfirm = jdbcTemplate.queryForObject(
                "SELECT status FROM bookings WHERE id = ?",
                String.class,
                expiredBookingId
        );
        assertEquals(BookingStatus.EXPIRED.name(), statusAfterConfirm);

        HttpResponse<String> hold2Res = postHold(userIds.get(1), showId, List.of("A6"));
        assertEquals(201, hold2Res.statusCode());
        long expiredBookingId2 = jsonMapper.readTree(hold2Res.body()).get("payload").get("bookingId").asLong();

        jdbcTemplate.update("UPDATE bookings SET expires_at = NOW() - INTERVAL '1 minute' WHERE id = ?", expiredBookingId2);
        jdbcTemplate.update("UPDATE show_seats SET lock_expires_at = NOW() - INTERVAL '1 minute' WHERE locked_by = ?", expiredBookingId2);

        int cleaned = expirationScheduler.releaseExpiredBookings();
        System.out.printf("[TEST expiration] scheduler cleaned=%d expired booking(s)%n", cleaned);
        assertEquals(1, cleaned);

        HttpResponse<String> reclaimRes = postHold(userIds.get(2), showId, List.of("A6"));
        assertEquals(201, reclaimRes.statusCode());
    }

    private HttpResponse<String> postHold(Long userId, Long targetShowId, List<String> seatNumbers) throws Exception {
        String seatsJson = seatNumbers.stream()
                .map(s -> "\"" + s + "\"")
                .collect(java.util.stream.Collectors.joining(","));
        String body = """
                {"userId":%d,"showId":%d,"seatNumbers":[%s]}
                """.formatted(userId, targetShowId, seatsJson);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v3/bms/booking/hold"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        System.out.printf("[HOLD user=%d seats=%s] %s -> status=%d, body=%s%n",
                userId, seatNumbers, Thread.currentThread(), response.statusCode(), response.body());
        return response;
    }

    private HttpResponse<String> postEmpty(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        System.out.printf("[POST %s] status=%d, body=%s%n", path, response.statusCode(), response.body());
        return response;
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        System.out.printf("[GET %s] status=%d, body=%s%n", path, response.statusCode(), response.body());
        return response;
    }
}