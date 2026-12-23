package com.pod.iot.auth;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
class UserRepository {

    private final JdbcClient jdbc;

    UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<User> findByEmail(String email) {
        return jdbc.sql("SELECT id, email, password_hash, role FROM users WHERE email = :email")
                .param("email", email)
                .query((rs, row) -> new User(rs.getLong("id"), rs.getString("email"),
                        rs.getString("password_hash"), Role.valueOf(rs.getString("role"))))
                .optional();
    }

    /** Returns the new id, or empty when the email is already taken. */
    Optional<Long> insertIfAbsent(String email, String passwordHash, Role role) {
        return jdbc.sql("""
                        INSERT INTO users (email, password_hash, role)
                        VALUES (:email, :passwordHash, :role)
                        ON CONFLICT (email) DO NOTHING
                        RETURNING id
                        """)
                .param("email", email)
                .param("passwordHash", passwordHash)
                .param("role", role.name())
                .query(Long.class)
                .optional();
    }
}
