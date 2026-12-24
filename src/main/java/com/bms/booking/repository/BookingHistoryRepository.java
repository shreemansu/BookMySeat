package com.bms.booking.repository;

import com.bms.booking.model.BookingHistory;
import com.bms.shows.model.ShowSeat;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;


@Repository
public class BookingHistoryRepository {

    private static final RowMapper<BookingHistory> BOOKING_HISTORY_ROW_MAPPER=(rs, rowNum) -> new BookingHistory(
            rs.getLong("booking_id"),
            rs.getLong("show_seat_id"),
            rs.getBigDecimal("price")
    );

    private final JdbcTemplate jdbcTemplate;

    public BookingHistoryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void batchInsert(Long bookingId, List<ShowSeat> seats){
        if(seats==null || seats.isEmpty()){
            return;
        }
        String sql= """
                insert into booking_history (booking_id,show_seat_id,price)
                values (?,?,?)
                """;
        jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                ShowSeat seat=seats.get(i);
                ps.setLong(1,bookingId);
                ps.setLong(2,seat.id());
                ps.setBigDecimal(3,seat.price());
            }

            @Override
            public int getBatchSize() {
                return seats.size();
            }
        });
    }

    public List<BookingHistory> findByBookingId(Long bookingId){
        String sql= """
                select booking_id,show_seat_id,price from booking_history where booking_id=? order by show_seat_id
                """;
        return jdbcTemplate.query(sql,BOOKING_HISTORY_ROW_MAPPER,bookingId);
    }
}