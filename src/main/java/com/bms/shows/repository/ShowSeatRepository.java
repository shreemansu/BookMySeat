package com.bms.shows.repository;

import com.bms.shows.enums.SeatCategory;
import com.bms.shows.enums.SeatStatus;
import com.bms.shows.model.ShowSeat;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

@Repository
public class ShowSeatRepository {

    private static final String SEAT_COLUMNS = "id, shows_id, seat_number, category, price, status, locked_by, lock_expires_at";

    private static final RowMapper<ShowSeat> SHOW_SEAT_ROW_MAPPER=(rs, rowNum) -> new ShowSeat(
            rs.getLong("id"),
            rs.getLong("shows_id"),
            rs.getString("seat_number"),
            SeatCategory.valueOf(rs.getString("category")),
            SeatStatus.valueOf(rs.getString("status")),
            rs.getBigDecimal("price"),
            rs.getObject("locked_by", Long.class),
            rs.getObject("lock_expires_at", OffsetDateTime.class)
    );

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate parameterJdbcTemplate;

    public ShowSeatRepository(JdbcTemplate jdbcTemplate, NamedParameterJdbcTemplate parameterJdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.parameterJdbcTemplate = parameterJdbcTemplate;
    }

    public void batchInsert(Long showId, List<ShowSeat> seats){
        if(seats.isEmpty()){
            return;
        }
        String sql= """
                insert into show_seats (shows_id,seat_number,category,price,status)
                values(?,?,?,?,'AVAILABLE')
                """;

        jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                ShowSeat seat=seats.get(i);
                ps.setLong(1,showId);
                ps.setString(2,seat.seatNumber());
                ps.setString(3,seat.seatCategory().name());
                ps.setBigDecimal(4,seat.price());
            }

            @Override
            public int getBatchSize() {
                return seats.size();
            }
        });

    }

    public List<ShowSeat> findByShowId(Long showId){
        String sql= "select "+SEAT_COLUMNS+" from show_seats where shows_id=? order by price desc,id asc";
        return jdbcTemplate.query(sql,SHOW_SEAT_ROW_MAPPER,showId);
    }

    public List<ShowSeat> lockSeatsBySeatNumbersForUpdateNonBlocking(Long showId,List<String> seatNumbers){
        if(seatNumbers==null || seatNumbers.isEmpty()){
            return List.of();
        }
        String sql= "select "+SEAT_COLUMNS + " "+"""
                from show_seats where shows_id=:showId and seat_number in (:seatNumbers)
                order by id
                for update nowait
                """;
        return parameterJdbcTemplate.query(sql, Map.of("showId",showId,"seatNumbers",seatNumbers),SHOW_SEAT_ROW_MAPPER);
    }

    public List<ShowSeat> lockSeatsByBookingIdForUpdate(Long bookingId){
        String sql="select "+SEAT_COLUMNS+" from show_seats where locked_by=? order by id for update";
        return jdbcTemplate.query(sql,SHOW_SEAT_ROW_MAPPER,bookingId);
    }

    public int markSeatsLocked(Long showId,List<Long> seatIds, Long bookingId, OffsetDateTime expiresAt){
        if(seatIds==null || seatIds.isEmpty()){
            return 0;
        }

        String sql= """
                update show_seats set status='LOCKED', locked_by=:bookingId, lock_expires_at=:expiresAt
                where shows_id=:showId and id in (:seatIds)
                and (status='AVAILABLE' or (status='LOCKED' and lock_expires_at<NOW()))
                """;
        return parameterJdbcTemplate.update(sql,Map.of(
                "showId", showId,
                "seatIds", seatIds,
                "bookingId", bookingId,
                "expiresAt", expiresAt));
    }

    public int releaseLockedSeats(Long bookingId){
        String sql= """
                update show_seats set status='AVAILABLE',locked_by=NULL, lock_expires_at=NULL
                where locked_by=? and status='LOCKED'
                """;
        return jdbcTemplate.update(sql, bookingId);
    }

    public int markSeatsBooked(Long bookingId){
        String sql= """
                update show_seats set status='BOOKED', lock_expires_at=NULL where locked_by=? and status='LOCKED'
                """;
        return jdbcTemplate.update(sql,bookingId);
    }
}