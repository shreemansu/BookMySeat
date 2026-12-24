package com.bms.user.repository;

import com.bms.user.model.User;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class UserRepository {

    private static final RowMapper<User> USER_ROW_MAPPER=(rs,rowNum)->new User(
            rs.getLong("id"),
            rs.getString("email"),
            rs.getString("full_name")
    );

    private final JdbcTemplate jdbcTemplate;

    public UserRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }


    public Long createUser(String email,String fullName){
        String sql= """
                insert into users (email,full_name) values (?,?) returning id
                """;
        return jdbcTemplate.queryForObject(sql, Long.class,email,fullName);
    }

    public Optional<User> findById(long id){
        String sql= """
                select * from users where id=?
                """;
        return jdbcTemplate.query(sql,USER_ROW_MAPPER,id).stream().findFirst();
    }

    public boolean findByEmail(String email){
        String sql= """
                select exists(select 1 from users where email=?)
                """;
        Boolean exists=jdbcTemplate.queryForObject(sql, Boolean.class,email);
        return Boolean.TRUE.equals(exists);
    }

    public boolean existsById(Long id){
        String sql= """
                select exists(select 1 from users where id=?)
                """;
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(sql, Boolean.class, id));
    }
}
