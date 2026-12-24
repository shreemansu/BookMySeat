package com.bms.booking.repository;

import com.bms.booking.dto.TicketBillResponse;
import com.bms.booking.enums.BookingStatus;
import com.bms.booking.model.Booking;
import com.bms.shows.enums.SeatCategory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class BookingRepository {

    private static final String BOOKING_COLUMNS ="id, user_id, shows_id, total_amount, status, expires_at, created_at, updated_at";

    private static final RowMapper<Booking> BOOKING_ROW_MAPPER=(rs, rowNum) -> new Booking(
            rs.getLong("id"),
            rs.getLong("user_id"),
            rs.getLong("shows_id"),
            rs.getBigDecimal("total_amount"),
            BookingStatus.valueOf(rs.getString("status")),
            rs.getObject("expires_at", OffsetDateTime.class),
            rs.getObject("created_at", OffsetDateTime.class),
            rs.getObject("updated_at", OffsetDateTime.class)
    );

    private final JdbcTemplate jdbcTemplate;

    public BookingRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Booking createBooking(Long userId,Long showId,BigDecimal totalAmount, BookingStatus status,OffsetDateTime expiresAt){
        String sql= """
                insert into bookings (user_id, shows_id, total_amount, status, expires_at)
                values (?,?,?,?,?)
                RETURNING\s""" + BOOKING_COLUMNS;

        return jdbcTemplate.queryForObject(sql,BOOKING_ROW_MAPPER,userId,showId,totalAmount,status.name(),expiresAt);
    }

    public Optional<Booking> findByIdForUpdate(Long bookingId){
        String sql="select "+BOOKING_COLUMNS+ " from bookings where id=? for update ";
        return jdbcTemplate.query(sql,BOOKING_ROW_MAPPER,bookingId).stream().findFirst();
    }

    public void updateStatusIfPending(Long bookingId, BookingStatus status){
        String sql= """
                update bookings set status=?, updated_at=now() where id=? and status='PENDING'
                """;
        jdbcTemplate.update(sql, status.name(), bookingId);
    }

    public List<Long> findExpiredPendingBookingIdsForUpdate(int batchSize) {
        String sql = """
            SELECT id
            FROM bookings
            WHERE status = 'PENDING'
              AND expires_at < NOW()
            ORDER BY id
            FOR UPDATE SKIP LOCKED
            LIMIT ?
            """;
        return jdbcTemplate.queryForList(sql, Long.class, batchSize);
    }

    public Optional<TicketBillResponse> findTicketBillById(Long id){
        String headerSql= """
                select b.id as booking_id,
                b.status,
                b.total_amount,
                b.created_at,
                u.full_name,
                u.email,
                s.movie_name,
                s.theatre_name,
                s.city,
                s.screen_name,
                s.start_time
                from bookings b
                join users u on u.id=b.user_id
                join shows s on s.id=b.shows_id
                where b.id=?
                """;

        String seatsSql= """
                select ss.seat_number,
                ss.category,
                bh.price
                from booking_history bh
                join show_seats ss on ss.id=bh.show_seat_id
                where bh.booking_id=?
                order by ss.seat_number
                """;

        List<TicketBillResponse.SeatBillItem> seatBillItems=jdbcTemplate.query(
                seatsSql,(rs, rowNum) -> new TicketBillResponse.SeatBillItem(
                        rs.getString("seat_number"),
                        SeatCategory.valueOf(rs.getString("category")),
                        rs.getBigDecimal("price")
                ),id);
        return jdbcTemplate.query(
                headerSql,
                (rs, rowNum) -> new TicketBillResponse(
                        rs.getLong("booking_id"),
                        BookingStatus.valueOf(rs.getString("status")),
                        rs.getString("full_name"),
                        rs.getString("email"),
                        rs.getString("movie_name"),
                        rs.getString("theatre_name"),
                        rs.getString("city"),
                        rs.getString("screen_name"),
                        rs.getObject("start_time", OffsetDateTime.class),
                        seatBillItems,
                        rs.getBigDecimal("total_amount"),
                        rs.getObject("created_at", OffsetDateTime.class)
                ),
                id
        ).stream().findFirst();
    }

}