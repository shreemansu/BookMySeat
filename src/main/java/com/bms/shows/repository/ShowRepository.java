package com.bms.shows.repository;

import com.bms.shows.model.Show;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

@Repository
public class ShowRepository {

    private static final RowMapper<Show> SHOW_ROW_MAPPER=(rs, rowNum) ->new Show(
            rs.getLong("id"),
            rs.getString("movie_name"),
            rs.getString("theatre_name"),
            rs.getString("city"),
            rs.getString("screen_name"),
            rs.getObject("start_time", OffsetDateTime.class),
            rs.getObject("end_time", OffsetDateTime.class)
    );

    private final JdbcTemplate jdbcTemplate;

    public ShowRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Long createShow(String movieName,String theatreName,String city,String screenName,OffsetDateTime startTime,OffsetDateTime endTime){
        String sql= """
                insert into shows (movie_name, theatre_name, city, screen_name, start_time, end_time)
                values(?,?,?,?,?,?)
                returning id
                """;
        return jdbcTemplate.queryForObject(sql, Long.class,movieName,theatreName,city,screenName,startTime,endTime);
    }

    public boolean existsById(Long id){
        String sql= """
                select exists(select 1 from shows where id=?)
                """;
        Boolean exists=jdbcTemplate.queryForObject(sql, Boolean.class,id);
        return Boolean.TRUE.equals(exists);
    }

}
